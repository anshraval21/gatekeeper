package com.gatekeeper.api_management_service.repository;

import com.gatekeeper.api_management_service.entity.ManagementUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ManagementUserRepository extends JpaRepository<ManagementUser, Long>{

    Optional<ManagementUser> findByUsername(String username);
    Optional<ManagementUser> findByOrganizationId(Long id);

    boolean existsByUsername(String username);
}
