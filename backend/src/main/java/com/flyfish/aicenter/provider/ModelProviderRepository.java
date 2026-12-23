package com.flyfish.aicenter.provider;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface ModelProviderRepository extends JpaRepository<ModelProviderEntity, String> {

    Optional<ModelProviderEntity> findByNameIgnoreCase(String name);

    Page<ModelProviderEntity> findByNameContainingIgnoreCaseOrBaseUrlContainingIgnoreCaseOrModelNameContainingIgnoreCase(
            String name, String baseUrl, String modelName, Pageable pageable);

    long countByEnabled(int enabled);

    Optional<ModelProviderEntity> findFirstByDecisionDefaultAndEnabled(int decisionDefault, int enabled);

    Optional<ModelProviderEntity> findFirstByRuleQaDefaultAndEnabled(int ruleQaDefault, int enabled);

    /** 标记新的决策默认模型前，清掉其它服务的旧标记。 */
    @Modifying
    @Query("update ModelProviderEntity p set p.decisionDefault = 0, p.updatedAt = :now "
            + "where p.decisionDefault = 1 and p.providerId <> :providerId")
    int clearOtherDecisionDefaults(@Param("providerId") String providerId, @Param("now") LocalDateTime now);

    /** 标记新的规则问答默认模型前，清掉其它服务的旧标记（不影响决策默认标记）。 */
    @Modifying
    @Query("update ModelProviderEntity p set p.ruleQaDefault = 0, p.updatedAt = :now "
            + "where p.ruleQaDefault = 1 and p.providerId <> :providerId")
    int clearOtherRuleQaDefaults(@Param("providerId") String providerId, @Param("now") LocalDateTime now);
}
