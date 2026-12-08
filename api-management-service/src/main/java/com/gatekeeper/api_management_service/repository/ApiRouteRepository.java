package com.gatekeeper.api_management_service.repository;

import com.gatekeeper.api_management_service.entity.ApiRoute;
import com.gatekeeper.api_management_service.entity.OrganizationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApiRouteRepository extends JpaRepository<ApiRoute, Long> {

    boolean existsByOrganizationIdAndRouteId(Long organizationId, String routeId);
    Optional<ApiRoute> findByIdAndOrganizationId(Long id, Long organizationId);
    List<ApiRoute> findAllByOrganizationId(Long organizationId);
    List<ApiRoute> findAllByActiveTrueAndOrganizationStatus(OrganizationStatus status);
}
