package com.flowforge.ai.entity;

import com.flowforge.ai.AiMode;
import com.flowforge.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "ai_conversations")
public class AiConversation extends BaseEntity {

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "organization_id", nullable = false, length = 36)
    private UUID organizationId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "user_id", nullable = false, length = 36)
    private UUID userId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 40)
    private AiMode mode = AiMode.CHAT;

    @Column(name = "context_entity_type", length = 40)
    private String contextEntityType;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "context_entity_id", length = 36)
    private UUID contextEntityId;
}
