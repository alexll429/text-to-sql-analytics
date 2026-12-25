package com.xule.text2sql.system;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lightweight smoke endpoint that does not touch the database.
 * M1: use this to confirm the application itself is running.
 */
@RestController
@RequestMapping("/api")
public class PingController {

    @GetMapping("/ping")
    public Map<String, Object> ping() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("service", "text-to-sql-analytics");
        body.put("version", "0.1.0-SNAPSHOT");
        return body;
    }
}
