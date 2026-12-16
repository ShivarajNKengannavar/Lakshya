package com.jobpilot.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.sql.DataSource;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/system")
public class SystemStatusController {

    private final DataSource dataSource;

    public SystemStatusController(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, String>> status() {
        Map<String, String> result = new LinkedHashMap<>();
        result.put("backend", "UP");

        try (var connection = dataSource.getConnection()) {
            result.put("database", connection.isValid(2) ? "UP" : "DOWN");
        } catch (Exception exception) {
            result.put("database", "DOWN");
        }

        return ResponseEntity.status("UP".equals(result.get("database"))
                ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).body(result);
    }
}
