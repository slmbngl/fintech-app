package com.fintransfer.repository;

import java.util.Optional;

import com.fintransfer.entity.AppUser;
import com.fintransfer.enums.UserRole;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmailIgnoreCase(String email);

    Optional<AppUser> findByCustomerId(Long customerId);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByRole(UserRole role);
}
