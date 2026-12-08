package com.gatekeeper.api_management_service.service;

import com.gatekeeper.api_management_service.dto.requestDto.HeaderRuleRequest;
import com.gatekeeper.api_management_service.dto.requestDto.RouteRequest;
import com.gatekeeper.api_management_service.dto.requestDto.RouteStatusRequest;
import com.gatekeeper.api_management_service.dto.responseDto.AuditRecordResponse;
import com.gatekeeper.api_management_service.dto.responseDto.RouteResponse;
import com.gatekeeper.api_management_service.dto.responseDto.RouteVersionResponse;
import com.gatekeeper.api_management_service.entity.*;
import com.gatekeeper.api_management_service.exception.ApiException;
import com.gatekeeper.api_management_service.repository.ApiRouteRepository;
import com.gatekeeper.api_management_service.repository.ControlPlaneAuditRecordRepository;
import com.gatekeeper.api_management_service.repository.RouteConfigurationVersionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class RouteService {

    private final ApiRouteRepository apiRouteRepository;
    private final RouteConfigurationVersionRepository versionRepository;
    private final ControlPlaneAuditRecordRepository auditRecordRepository;
    private final TenantContext tenantContext;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public RouteService(ApiRouteRepository apiRouteRepository, RouteConfigurationVersionRepository versionRepository,
                        ControlPlaneAuditRecordRepository auditRecordRepository, TenantContext tenantContext,
                        AuditService auditService, ObjectMapper objectMapper){
        this.apiRouteRepository = apiRouteRepository;
        this.versionRepository = versionRepository;
        this.auditRecordRepository = auditRecordRepository;
        this.tenantContext = tenantContext;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public RouteResponse create(RouteRequest request){
        long startedAt = System.nanoTime();

        Organization organization = tenantContext.getOrganization();
        validate(request, organization);

        if(apiRouteRepository.existsByOrganizationIdAndRouteId(organization.getId(), request.getRouteId())){
            throw new ApiException(HttpStatus.CONFLICT, "Route ID already exists for this organizations");
        }

        ApiRoute route = new ApiRoute();
        route.setOrganization(organization);
        route.setConfigurationVersion(1L);
        route.setCreatedAt(LocalDateTime.now());
        apply(route, request);

        saveVersion(route, "CREATED");

        auditService.record(organization, "CREATE_ROUTE", "API_ROUTE", route.getRouteId(),
                startedAt, "Route configuration version 1 created");

        return RouteResponse.from(route);
    }

    @Transactional(readOnly = true)
    public List<RouteResponse> findAllForTenant() {
        Organization organization = tenantContext.getOrganization();
        return toResponses(apiRouteRepository.findAllByOrganizationId(organization.getId()));
    }

    @Transactional(readOnly = true)
    public RouteResponse findById(Long id) {
        Organization organization = tenantContext.getOrganization();
        return RouteResponse.from(getOwnedRoute(id, organization.getId()));
    }

    @Transactional
    public RouteResponse update(Long id, RouteRequest request){
        long startedAt = System.nanoTime();

        Organization organization = tenantContext.getOrganization();
        ApiRoute route = getOwnedRoute(id, organization.getId());

        if(!route.getRouteId().equals(request.getRouteId())){
            throw new ApiException(HttpStatus.BAD_REQUEST, "Route Id cannot be changed");
        }
        validate(request, organization);
        route.setConfigurationVersion(route.getConfigurationVersion() + 1);
        apply(route, request);

        saveVersion(route, "UPDATED");

        auditService.record(organization, "UPDATE_ROUTE", "API_ROUTE", route.getRouteId(),
                startedAt, "Route configuration version " + route.getConfigurationVersion() + " created");

        return RouteResponse.from(route);
    }

    @Transactional
    public RouteResponse changeStatus(Long id, RouteStatusRequest request){
        long startedAt = System.nanoTime();

        Organization organization = tenantContext.getOrganization();
        ApiRoute route = getOwnedRoute(id, organization.getId());
        route.setActive(request.getActive());
        route.setConfigurationVersion(route.getConfigurationVersion() + 1);
        route.setUpdatedAt(LocalDateTime.now());

        String changeType = request.getActive() ? "ACTIVATED" : "DEACTIVATED";
        String action = request.getActive() ? "ACTIVATE_ROUTE" : "DEACTIVATE_ROUTE";

        saveVersion(route, changeType);

        auditService.record(organization, action, "API_ROUTE", route.getRouteId(), startedAt,
                "Route configuration version " + route.getConfigurationVersion() + " created");

        return RouteResponse.from(route);
    }

    @Transactional
    public void delete(Long id){
        long startedAt = System.nanoTime();

        Organization organization = tenantContext.getOrganization();
        ApiRoute route = getOwnedRoute(id, organization.getId());
        route.setUpdatedAt(LocalDateTime.now());

        saveVersion(route, "DELETED");

        auditService.record(organization, "DELETE_ROUTE", "API_ROUTE", route.getRouteId(),
                startedAt, "Api route is deleted version: " +route.getConfigurationVersion());

        apiRouteRepository.delete(route);
    }

    @Transactional(readOnly = true)
    public List<RouteVersionResponse> getVersions(String routeId){
        Organization organization = tenantContext.getOrganization();

        List<RouteVersionResponse> response = new ArrayList<>();

        List<RouteConfigurationVersion> versions = versionRepository
                .findAllByOrganizationIdAndRouteIdOrderByVersionNumberDesc(organization.getId(), routeId);

        for(RouteConfigurationVersion version : versions){
            response.add(RouteVersionResponse.from(version));
        }
        return response;
    }

    @Transactional(readOnly = true)
    public List<RouteResponse> findAllActiveForGateway() {
        return toResponses(apiRouteRepository.findAllByActiveTrueAndOrganizationStatus(OrganizationStatus.ACTIVE));
    }

    @Transactional(readOnly = true)
    public List<AuditRecordResponse> getAuditRecords(){
        Organization organization = tenantContext.getOrganization();
        List<AuditRecordResponse> response = new ArrayList<>();

        List<ControlPlaneAuditRecord> records = auditRecordRepository
                .findAllByOrganizationIdOrderByCreatedAtDesc(organization.getId());

        for(ControlPlaneAuditRecord record : records){
            response.add(AuditRecordResponse.from(record));
        }
        return response;
    }

    private ApiRoute getOwnedRoute(Long id, Long organizationId){
        return apiRouteRepository.findByIdAndOrganizationId(id, organizationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Route not found"));
    }

    private List<RouteResponse> toResponses(List<ApiRoute> routes){
        List<RouteResponse> response = new ArrayList<>();
        for(ApiRoute route : routes){
            response.add(RouteResponse.from(route));
        }
        return response;
    }

    private void validate(RouteRequest request, Organization organization){
        String tenantPrefix = "/" + organization.getSlug() + "/";

        if(!request.getPathPattern().startsWith(tenantPrefix)){
            throw new ApiException(HttpStatus.BAD_REQUEST, "Pathpattern must start with tenant prefix : "
                        + tenantPrefix);
        }

        if(!request.getTargetPathPrefix().startsWith("/")){
            throw new ApiException(HttpStatus.BAD_REQUEST, "Target Path Prefix must start with /");
        }

        try {
            URI uri = URI.create(request.getTargetBaseUrl());
            if(!"http".equalsIgnoreCase(uri.getScheme()) && !"https".equalsIgnoreCase(uri.getScheme())){
                throw new IllegalArgumentException();
            }
        }
        catch (IllegalArgumentException exception){
            throw new ApiException(HttpStatus.BAD_REQUEST, "Target Base Url must be valid HTTP or HTTPS url");
        }
        normalizeMethods(request.getAllowedMethods());

        for (HeaderRuleRequest rule : request.getHeaderRules()){
            String direction = rule.getDirection().toUpperCase(Locale.ENGLISH);
            String action = rule.getAction().toUpperCase(Locale.ENGLISH);

            if(!"REQUEST".equals(direction) && !"RESPONSE".equals(direction)){
                throw new ApiException(HttpStatus.BAD_REQUEST, "Header direction must be REQUEST or RESPONSE");
            }

            if(!"ADD".equals(action) && !"REMOVE".equals(action)){
                throw new ApiException(HttpStatus.BAD_REQUEST, "Header action must be ADD or REMOVE");
            }

            if("ADD".equals(action) && (rule.getHeaderValue() == null || rule.getHeaderValue().isBlank())){
                throw new ApiException(HttpStatus.BAD_REQUEST, "ADD header rules require header value");
            }
        }
    }

    private Set<String> normalizeMethods(Set<String> methods){
        Set<String> normalized = new HashSet<>();

        for(String method : methods){
            String value = method.toUpperCase(Locale.ENGLISH);

            try {
                HttpStatus.valueOf(value);
            }
            catch (IllegalArgumentException exception){
                throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported Http method" + method);
            }
            normalized.add(value);
        }
        return normalized;
    }

    private void saveVersion(ApiRoute route, String changeType){
        RouteConfigurationVersion version = new RouteConfigurationVersion();
        version.setChangeType(changeType);
        version.setOrganization(route.getOrganization());
        version.setRouteId(route.getRouteId());
        version.setVersionNumber(route.getConfigurationVersion());
        version.setConfigurationSnapshot(objectMapper.writeValueAsString(RouteResponse.from(route)));
        version.setCreatedAt(LocalDateTime.now());
        versionRepository.save(version);
    }

    private void apply(ApiRoute route, RouteRequest request){
        route.setRouteId(request.getRouteId());
        route.setName(request.getName());
        route.setPathPattern(request.getPathPattern());
        route.setTargetBaseUrl(request.getTargetBaseUrl());
        route.setTargetPathPrefix(request.getTargetPathPrefix());
        route.setRequestPerMinute(request.getRequestsPerMinute());
        route.setResponseTimeoutMs(request.getResponseTimeoutMs());
        route.setIdempotencyEnabled(request.isIdempotencyEnabled());
        route.setActive(request.isActive());
        route.setUpdatedAt(LocalDateTime.now());
        route.setAllowedMethods(normalizeMethods(request.getAllowedMethods()));

        route.getHeaderRules().clear();

        for(HeaderRuleRequest ruleRequest : request.getHeaderRules()){
            RouteHeaderRule rule = new RouteHeaderRule();
            rule.setRoute(route);
            rule.setDirection(ruleRequest.getDirection().toUpperCase(Locale.ENGLISH));
            rule.setAction(ruleRequest.getAction().toUpperCase(Locale.ENGLISH));
            rule.setHeaderName(ruleRequest.getHeaderName());
            rule.setHeaderValue(ruleRequest.getHeaderValue());
            rule.setCreatedAt(LocalDateTime.now());
            rule.setUpdatedAt(LocalDateTime.now());
            route.getHeaderRules().add(rule);
        }
    }
}
