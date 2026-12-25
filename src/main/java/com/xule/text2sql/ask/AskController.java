package com.xule.text2sql.ask;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.xule.text2sql.observability.AskMetrics;
import com.xule.text2sql.observability.AuditService;

@RestController
@RequestMapping("/api")
public class AskController {

    private final AskService askService;
    private final AskMetrics askMetrics;
    private final AuditService auditService;

    public AskController(AskService askService, AskMetrics askMetrics, AuditService auditService) {
        this.askService = askService;
        this.askMetrics = askMetrics;
        this.auditService = auditService;
    }

    @PostMapping("/ask")
    public AskResponse ask(@Valid @RequestBody AskRequest request) {
        AskResponse response = askService.ask(request);
        askMetrics.record(response);
        auditService.record(response);
        return response;
    }
}
