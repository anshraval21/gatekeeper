package com.gatekeeper.api_management_service.service;

import com.gatekeeper.api_management_service.entity.ControlPlaneAuditRecord;
import com.gatekeeper.api_management_service.entity.Organization;
import com.gatekeeper.api_management_service.repository.ControlPlaneAuditRecordRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

@Service
public class AuditService {

    private final ControlPlaneAuditRecordRepository auditRecordRepository;

    public AuditService(ControlPlaneAuditRecordRepository auditRecordRepository){
        this.auditRecordRepository = auditRecordRepository;
    }

    public void record(Organization organization, String action, String resourceType,
                       String resourceId, long startedAt, String details){
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        String actor = authentication == null ? "System" : authentication.getName();

        ControlPlaneAuditRecord record = new ControlPlaneAuditRecord();

        record.setOrganization(organization);
        record.setAction(action);
        record.setActor(actor);
        record.setResourceType(resourceType);
        record.setResourceId(resourceId);
        record.setCorrelationId(getCorrelationId());
        record.setDurationMs((System.nanoTime() - startedAt)/1000000);
        record.setResult("SUCCESS");
        record.setCreatedAt(LocalDateTime.now());
        record.setDetails(details);

        auditRecordRepository.save(record);
    }

    private String getCorrelationId(){
        if(!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes)){
            return null;
        }
        HttpServletRequest request = ((ServletRequestAttributes) RequestContextHolder.getRequestAttributes()).getRequest();
        return request.getHeader("X-Correlation-ID");
    }
}
