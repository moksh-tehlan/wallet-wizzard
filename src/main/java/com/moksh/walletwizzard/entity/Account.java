package com.moksh.walletwizzard.entity;

import java.math.BigDecimal;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.moksh.walletwizzard.enums.AccountSubType;
import com.moksh.walletwizzard.enums.AccountType;
import com.moksh.walletwizzard.enums.NormalBalance;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.util.UUID;

@Entity
@Table(name = "accounts")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Account extends Auditable {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.TIME)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private AccountType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private NormalBalance normalBalance;

    @Enumerated(EnumType.STRING)
    @Column(name = "sub_type")
    private AccountSubType subType;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Account parent;

    @Column(nullable = false)
    @Builder.Default
    private boolean isSystem = false;

    @Column(nullable = false)
    @Builder.Default
    private boolean isActive = true;

    private String notes;

    // Credit cards only: limit and billing cycle (day of month, 1–28).
    @Column(name = "credit_limit", precision = 18, scale = 2)
    private BigDecimal creditLimit;

    /** This card uses another card's limit (an add-on, e.g. UPI RuPay on HDFC Millennia): that card's id. */
    @Column(name = "limit_shared_with")
    private UUID limitSharedWith;

    @Column(name = "statement_day")
    private Integer statementDay;

    @Column(name = "due_day")
    private Integer dueDay;

    @Version
    @Builder.Default
    private Long version = 0L;
}
