# Monitoring & Alerting Setup (Prometheus + kube-state-metrics + Grafana)

This directory contains the monitoring configuration, Grafana dashboard JSON export, and Grafana unified alerting rule for the **Online Food Ordering System**.

## Files

- `../prometheus/prometheus.yml` — Prometheus scrape config targeting `backend.food-ordering.svc.cluster.local:8080/actuator/prometheus` and `kube-state-metrics.monitoring.svc.cluster.local:8080/metrics`.
- `grafana/food-ordering-dashboard.json` — Exported Grafana dashboard JSON (**Food Ordering Application Performance**).
- `grafana/alert-rule.yaml` — Grafana unified alerting rule (**High P95 HTTP Response Latency (> 1s for 2m)**).
- `../k8s/monitoring/` — Kubernetes manifests deploying the `monitoring` namespace, `kube-state-metrics`, `prometheus`, Grafana provisioning ConfigMaps, and `grafana`.

## Reproduce the Monitoring Stack

1. Deploy the monitoring manifests into the cluster:

```bash
kubectl apply -f k8s/monitoring/
```

2. Wait for all pods in `monitoring` to become ready:

```bash
kubectl get pods,svc -n monitoring
```

3. Access the services (mapped in `k8s/kind-config.yaml`):
   - **Prometheus:** `http://localhost:30090` (`NodePort 30090`)
   - **Grafana:** `http://localhost:30300` (`NodePort 30300`, credentials `admin` / `admin`)

4. Verify targets in Prometheus (`http://localhost:30090/targets`):
   - `food-ordering-spring` -> `UP`
   - `kube-state-metrics` -> `UP`
   - `prometheus` -> `UP`

5. Test the 3 PromQL queries in Prometheus (`http://localhost:30090/graph`):
   - **HTTP Request Rate:**
     `sum(rate(http_server_requests_seconds_count[5m]))`
   - **95th Percentile Latency:**
     `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket[5m])))`
   - **HTTP 5xx Response Rate:**
     `sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))`

6. Test the Grafana Alert Rule (`High P95 HTTP Response Latency (> 1s for 2m)`):
   - Send controlled slow requests for >2 minutes to exceed 1s P95 latency while staying above the minimum traffic guard (`> 0.05 req/s`):

```bash
# PowerShell controlled latency test
$end = (Get-Date).AddSeconds(165)
while ((Get-Date) -lt $end) {
  Invoke-RestMethod "http://localhost:30080/api/menu?delayMs=1500" | Out-Null
  Start-Sleep -Milliseconds 300
}
```

   - Check `http://localhost:30300/alerting/list` or `http://localhost:30300/alerting/grafana/food-ordering-p95-latency-high/view` to observe the state transition `Normal` -> `Pending` -> `Firing`.
