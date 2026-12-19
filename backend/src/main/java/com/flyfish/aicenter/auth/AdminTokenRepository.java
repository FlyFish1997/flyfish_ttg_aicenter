package com.flyfish.aicenter.auth;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminTokenRepository extends JpaRepository<AdminTokenEntity, String> {

    void deleteByUserId(String userId);
}
