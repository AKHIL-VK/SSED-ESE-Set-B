package edu.lab.food;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class MenuController {
  private final JdbcTemplate jdbcTemplate;
  private final ObjectMapper objectMapper;

  public MenuController(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
    this.jdbcTemplate = jdbcTemplate;
    this.objectMapper = objectMapper;
  }

  @PostConstruct
  public void initDatabase() {
    jdbcTemplate.execute(
        "CREATE TABLE IF NOT EXISTS menu_items ("
            + "id INT PRIMARY KEY, "
            + "name VARCHAR(255) NOT NULL, "
            + "price INT NOT NULL)");
    jdbcTemplate.execute(
        "CREATE TABLE IF NOT EXISTS food_orders ("
            + "id BIGINT AUTO_INCREMENT PRIMARY KEY, "
            + "order_id VARCHAR(64) NOT NULL, "
            + "items_json TEXT NOT NULL, "
            + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

    Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM menu_items", Integer.class);
    if (count != null && count == 0) {
      jdbcTemplate.update("INSERT INTO menu_items (id, name, price) VALUES (1, 'Margherita Pizza', 249)");
      jdbcTemplate.update("INSERT INTO menu_items (id, name, price) VALUES (2, 'Veg Burger', 129)");
      jdbcTemplate.update("INSERT INTO menu_items (id, name, price) VALUES (3, 'Pasta Alfredo', 199)");
    }
  }

  private void applyOptionalDelay(long delayMs) {
    if (delayMs > 0) {
      long bounded = Math.min(delayMs, 10000L);
      try {
        Thread.sleep(bounded);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
  }

  @GetMapping("/menu")
  public List<Map<String, Object>> menu(@RequestParam(defaultValue = "0") long delayMs) {
    applyOptionalDelay(delayMs);
    return jdbcTemplate.queryForList("SELECT id, name, price FROM menu_items ORDER BY id ASC");
  }

  @PostMapping("/orders")
  public Map<String, Object> order(
      @RequestBody Map<String, Object> body,
      @RequestParam(defaultValue = "0") long delayMs) throws JsonProcessingException {
    applyOptionalDelay(delayMs);
    String orderId = "FOOD-" + System.currentTimeMillis();
    Object items = body.getOrDefault("items", List.of());
    String itemsJson = objectMapper.writeValueAsString(items);
    jdbcTemplate.update(
        "INSERT INTO food_orders (order_id, items_json) VALUES (?, ?)", orderId, itemsJson);
    return Map.of("message", "Demo order received", "orderId", orderId, "items", items);
  }

  @GetMapping("/orders")
  public List<Map<String, Object>> orders() {
    return jdbcTemplate.queryForList(
        "SELECT id, order_id AS orderId, items_json AS itemsJson, created_at AS createdAt "
            + "FROM food_orders ORDER BY id DESC LIMIT 20");
  }

  @GetMapping("/simulate-error")
  public ResponseEntity<Map<String, String>> simulateError() {
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(Map.of("error", "Simulated internal server error for observability testing"));
  }

  @GetMapping("/health")
  public ResponseEntity<Map<String, String>> health() {
    return HealthController.checkDatabaseHealth(jdbcTemplate);
  }
}

@RestController
class HealthController {
  private final JdbcTemplate jdbcTemplate;

  HealthController(JdbcTemplate jdbcTemplate) {
    this.jdbcTemplate = jdbcTemplate;
  }

  static ResponseEntity<Map<String, String>> checkDatabaseHealth(JdbcTemplate jdbcTemplate) {
    try {
      Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
      if (result != null && result == 1) {
        return ResponseEntity.ok(Map.of("status", "ok", "database", "up"));
      }
      return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
          .body(Map.of("status", "degraded", "database", "down"));
    } catch (Exception ex) {
      return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
          .body(Map.of("status", "degraded", "database", "down"));
    }
  }

  @GetMapping("/health")
  public ResponseEntity<Map<String, String>> health() {
    return checkDatabaseHealth(jdbcTemplate);
  }
}
