# Online Food Ordering System — Kubernetes Deployment & Observability (SET B — SSED AI316B)

Fullstack **Online Food Ordering System** (**Campus Eats**) containerized with multi-stage Docker builds, deployed on Kubernetes (`kind`) with MySQL PVC persistence, ConfigMaps, Secrets, Health Probes, and Ingress, and monitored end-to-end with **Spring Boot Actuator**, **Prometheus**, **kube-state-metrics**, and **Grafana** (dashboard + latency alerting).

## Student & Submission Details

- **Name:** Akhil Pratap Singh
- **University Roll Number:** `202401100400021`
- **Forked Repository:** https://github.com/AKHIL-VK/SSED-ESE-Set-B
- **Upstream Pull Request:** https://github.com/atindeRR/SSED-ESE-Set-B/pull/33

---

## Live Endpoints & Registry Links

| Resource | URL / Reference |
|---|---|
| Frontend (NodePort) | `http://localhost:30080` |
| Frontend (NGINX Ingress) | `http://localhost:8888` |
| Backend Health Probe (via Ingress / NodePort) | `http://localhost:8888/health` / `http://localhost:30080/health` |
| Spring Boot Prometheus Metrics | `http://localhost:30080/actuator/prometheus` |
| Prometheus UI & Targets | `http://localhost:30090` / `http://localhost:30090/targets` |
| Grafana UI (`admin` / `admin`) | `http://localhost:30300` |
| Grafana Dashboard | `http://localhost:30300/d/food-ordering-perf` |
| Backend Docker Hub Image | [`akhilheat123/food-ordering-backend:1.0.0`](https://hub.docker.com/r/akhilheat123/food-ordering-backend) |
| Frontend Docker Hub Image | [`akhilheat123/food-ordering-frontend:1.0.0`](https://hub.docker.com/r/akhilheat123/food-ordering-frontend) |

---

## Repository Structure

```text
.
├── backend/                          # Spring Boot 3.3.5 REST API + Actuator + Micrometer + JDBC
│   ├── Dockerfile                    # Multi-stage Maven + Eclipse Temurin 17 JRE runtime
│   ├── pom.xml
│   └── src/main/
│       ├── java/edu/lab/food/
│       │   ├── FoodApiApplication.java
│       │   └── MenuController.java   # MySQL-backed /api/menu, /api/orders, /health, /api/simulate-error
│       └── resources/
│           └── application.properties
├── frontend/                         # Angular 18 standalone SPA + Nginx reverse proxy
│   ├── Dockerfile                    # Multi-stage Node 20 build + Nginx 1.27 Alpine runtime
│   ├── nginx.conf
│   └── src/
├── k8s/                              # Q1 Kubernetes manifests (food-ordering namespace)
│   ├── kind-config.yaml
│   ├── 00-namespace.yaml
│   ├── 01-configmap.yaml
│   ├── 02-secret.yaml
│   ├── 03-database-pvc.yaml
│   ├── 04-database.yaml
│   ├── 05-backend.yaml
│   ├── 06-frontend.yaml
│   ├── 07-ingress.yaml
│   └── monitoring/                   # Q2 Kubernetes monitoring manifests (monitoring namespace)
│       ├── 00-monitoring-namespace.yaml
│       ├── 01-kube-state-metrics.yaml
│       ├── 02-prometheus.yaml
│       ├── 03-grafana-provisioning.yaml
│       └── 04-grafana.yaml
├── monitoring/                       # Monitoring documentation, dashboard export & alert rule
│   ├── README.md
│   └── grafana/
│       ├── food-ordering-dashboard.json
│       └── alert-rule.yaml
├── prometheus/
│   └── prometheus.yml
├── docs/screenshots/                 # Verification screenshots for Q1 & Q2
├── docker-compose.yml
└── README.md
```

---

## Q1 — Containerization & Kubernetes Deployment

### Part A — Multi-Stage Docker Builds & Registry Push

- **Backend (`backend/Dockerfile`):**
  - Stage 1 (`maven:3.9.9-eclipse-temurin-17-alpine`) resolves Maven dependencies offline and packages `food-api-1.0.0.jar`.
  - Stage 2 (`eclipse-temurin:17-jre-alpine`) runs as non-root user `appuser` exposing port `8080`.
  - MySQL connectivity is configured via environment variables (`DB_HOST`, `DB_PORT`, `DB_NAME`, `SERVER_PORT`, `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`).
- **Frontend (`frontend/Dockerfile`):**
  - Stage 1 (`node:20-alpine`) installs dependencies and runs `ng build --configuration production`.
  - Stage 2 (`nginx:1.27-alpine`) serves `/usr/share/nginx/html` and proxies `/api/`, `/actuator/`, and `/health` to `http://backend:8080`.

```bash
# Build & tag images
docker build -t akhilheat123/food-ordering-backend:1.0.0 -t akhilheat123/food-ordering-backend:latest ./backend
docker build -t akhilheat123/food-ordering-frontend:1.0.0 -t akhilheat123/food-ordering-frontend:latest ./frontend

# Push to Docker Hub
docker push akhilheat123/food-ordering-backend:1.0.0
docker push akhilheat123/food-ordering-backend:latest
docker push akhilheat123/food-ordering-frontend:1.0.0
docker push akhilheat123/food-ordering-frontend:latest
```

### Part B — Kubernetes Deployment (`food-ordering` Namespace)

1. Create the Kind cluster and install `ingress-nginx`:

```bash
kind create cluster --name food-ordering --config k8s/kind-config.yaml
kubectl apply -f https://raw.githubusercontent.com/kubernetes/ingress-nginx/main/deploy/static/provider/kind/deploy.yaml
```

2. Apply all application manifests:

```bash
kubectl apply -f k8s/00-namespace.yaml -f k8s/01-configmap.yaml -f k8s/02-secret.yaml -f k8s/03-database-pvc.yaml -f k8s/04-database.yaml -f k8s/05-backend.yaml -f k8s/06-frontend.yaml -f k8s/07-ingress.yaml
```

Key manifest highlights:
- **Namespace:** `food-ordering` (`k8s/00-namespace.yaml`)
- **ConfigMap (`food-config`):** `DB_HOST=mysql.food-ordering.svc.cluster.local`, `DB_PORT=3306`, `DB_NAME=food`, `SERVER_PORT=8080`, `SPRING_DATASOURCE_URL`
- **Secret (`food-secret`):** MySQL and Spring datasource credentials
- **PVC (`mysql-pvc`):** `2Gi` (`ReadWriteOnce`) dynamically bound to `standard` (`rancher.io/local-path`)
- **MySQL Deployment & ClusterIP Service (`mysql:3306`):** `Recreate` strategy, volume mounted at `/var/lib/mysql`, `mysqladmin ping` probes
- **Backend Deployment & ClusterIP Service (`backend:8080`):** `wait-for-mysql` initContainer, CPU/memory requests & limits (`200m/256Mi` -> `500m/512Mi`), liveness & readiness probes on `GET /health`
- **Frontend Deployment, NodePort Service (`30080`), & NGINX Ingress (`k8s/07-ingress.yaml`):** CPU/memory requests & limits (`50m/64Mi` -> `200m/128Mi`), probes on `/nginx-health`

### Q1 Verification Output

```text
$ kubectl get pods,svc,pvc,ingress -n food-ordering
NAME                            READY   STATUS    RESTARTS   AGE
pod/backend-594d967566-5x4s2    1/1     Running   0          26m
pod/frontend-5765d485c7-x8kfc   1/1     Running   0          26m
pod/mysql-868984bdf5-k45bf      1/1     Running   0          2m20s

NAME               TYPE        CLUSTER-IP      EXTERNAL-IP   PORT(S)        AGE
service/backend    ClusterIP   10.96.125.144   <none>        8080/TCP       26m
service/frontend   NodePort    10.96.120.19    <none>        80:30080/TCP   27m
service/mysql      ClusterIP   10.96.58.196    <none>        3306/TCP       33m

NAME                              STATUS   VOLUME                                     CAPACITY   ACCESS MODES   STORAGECLASS   AGE
persistentvolumeclaim/mysql-pvc   Bound    pvc-192562e2-7afd-406a-a954-20988d9c8b25   2Gi        RWO            standard       33m

NAME                                              CLASS   HOSTS   ADDRESS     PORTS   AGE
ingress.networking.k8s.io/food-ordering-ingress   nginx   *       localhost   80      13m
```

Database persistence was verified by deleting the MySQL pod (`kubectl delete pod -l app=mysql -n food-ordering`), waiting for `mysql` to become Ready again, and confirming previously submitted orders (`FOOD-1797583431121`, `FOOD-1797584018459`) remained intact in `GET /api/orders`.

#### Frontend & Demo Order Evidence

![Campus Eats Frontend UI](docs/screenshots/01-frontend-ui.png)

---

## Q2 — Performance Monitoring, Dashboarding & Alerting

### Part A — Spring Boot Actuator, Prometheus & PromQL Queries

1. `backend/src/main/resources/application.properties` enables Actuator `/health`, `/info`, `/prometheus`, and Micrometer HTTP histogram buckets:
   ```properties
   management.endpoints.web.exposure.include=health,info,prometheus
   management.endpoint.health.probes.enabled=true
   management.prometheus.metrics.export.enabled=true
   management.metrics.distribution.percentiles-histogram.http.server.requests=true
   ```
2. Deploy the monitoring stack (`monitoring` namespace, `kube-state-metrics`, `prometheus`, `grafana`):
   ```bash
   kubectl apply -f k8s/monitoring/
   ```
3. Prometheus scrapes `backend.food-ordering.svc.cluster.local:8080/actuator/prometheus` (`job="food-ordering-spring"`) and `kube-state-metrics.monitoring.svc.cluster.local:8080` (`job="kube-state-metrics"`).

![Prometheus Targets UP](docs/screenshots/02-prometheus-targets.png)

#### PromQL Queries & Interpretation

1. **HTTP Request Rate**
   ```promql
   sum(rate(http_server_requests_seconds_count[5m]))
   ```
   - **Observed result:** `0.706 req/s` during active load testing.
   - **Interpretation:** Measures total inbound HTTP requests per second handled by the Spring Boot backend across all endpoints and status codes over a 5-minute sliding window.

   ![PromQL Query 1 - HTTP Request Rate](docs/screenshots/03-promql-request-rate.png)

2. **95th Percentile HTTP Response Latency**
   ```promql
   histogram_quantile(
     0.95,
     sum by (le) (
       rate(http_server_requests_seconds_bucket[5m])
     )
   )
   ```
   - **Observed result:** `~0.08s` under normal requests, spiking to `1.749s` during the controlled latency test (`?delayMs=1500`).
   - **Interpretation:** Computes the 95th percentile response duration across all endpoints from Micrometer's cumulative histogram buckets (`le`), meaning 95% of requests finish faster than this value.

   ![PromQL Query 2 - P95 Response Latency](docs/screenshots/04-promql-p95-latency.png)

3. **HTTP 5xx Response Rate**
   ```promql
   sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))
   ```
   - **Observed result:** `0 req/s` during normal operation; `0.0205 req/s` when `/api/simulate-error` returned HTTP 500 responses.
   - **Interpretation:** Tracks the rate of server-side `5xx` errors per second so regressions or downstream database failures are detected immediately.

   ![PromQL Query 3 - HTTP 5xx Response Rate](docs/screenshots/05-promql-5xx-rate.png)

---

### Part B — Grafana Dashboard (`Food Ordering Application Performance`)

Grafana is provisioned automatically with the `Prometheus` datasource (`uid: prometheus-ds`) and the **Food Ordering Application Performance** dashboard (`monitoring/grafana/food-ordering-dashboard.json`) containing four panels:
1. **HTTP Request Rate Over Time** (`sum(rate(http_server_requests_seconds_count[5m]))`) — Time series (`reqps`)
2. **95th Percentile HTTP Response Latency** (`histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket[5m])))`) — Time series (`s`) with `1s` red threshold line
3. **HTTP 5xx Response Rate** (`sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))`) — Time series (`reqps`)
4. **Backend Pod Availability & Readiness** (`sum(kube_pod_status_ready{namespace="food-ordering", pod=~"backend-.*", condition="true"})`) — Stat panel powered by `kube-state-metrics` showing `1` Ready Pod

![Grafana Dashboard](docs/screenshots/06-grafana-dashboard.png)

---

### Part C — Grafana Latency Alert Rule & Controlled Firing Demonstration

- **Rule Name:** `High P95 HTTP Response Latency (> 1s for 2m)` (`monitoring/grafana/alert-rule.yaml`)
- **Evaluation Interval:** `30s` | **Pending Period (`for`):** `2m`
- **Queries & Condition:**
  - **Query A:** `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket[2m])))`
  - **Query B (Minimum-Traffic Guard):** `sum(rate(http_server_requests_seconds_count[2m]))`
  - **Condition C:** `($A > 1) && ($B > 0.05)`
- **How false alerts are avoided when traffic is idle:** When there are no requests, `rate(...[2m])` is `0` and `histogram_quantile` returns `NaN`. Combining `($A > 1)` with `($B > 0.05)` (requiring > 0.05 req/s) and `noDataState: OK` ensures the alert never fires during idle periods or single stray health-probe blips.
- **Controlled Demonstration:** Sending requests to `GET /api/menu?delayMs=1500` for ~2.5 minutes drove Query A to `1.61777s` and Query B to `0.44492 req/s`, transitioning the rule from `Normal` -> `Pending` -> **`Firing`**.

![Grafana Alert Rules List](docs/screenshots/07-grafana-alert-list.png)

![Grafana Alert Rule Firing](docs/screenshots/08-grafana-alert-detail.png)
