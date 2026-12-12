package com.moksh.walletwizzard.entity;

import com.moksh.walletwizzard.enums.BillingCycle;
import com.moksh.walletwizzard.enums.RecurringSide;
import com.moksh.walletwizzard.enums.ScheduleType;
import com.moksh.walletwizzard.enums.SubscriptionStatus;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UuidGenerator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "subscriptions")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Subscription extends Auditable {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.TIME)
    @Column(updatable = false, nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BillingCycle billingCycle;

    private LocalDate nextBillingDate;

    /** Bank account or credit card that pays for this subscription. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_account_id")
    private Account paymentAccount;

    /** Expense account (DEBIT side) or income account (CREDIT side). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "expense_account_id")
    private Account categoryAccount;

    /** DEBIT = outgoing bill; CREDIT = incoming recurring income. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private RecurringSide side = RecurringSide.DEBIT;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private ScheduleType scheduleType = ScheduleType.FIXED_DAY;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private SubscriptionStatus status = SubscriptionStatus.ACTIVE;

    private String notes;

    /** When true the daily scheduler records each payment on its due date; otherwise it's recorded
     *  manually or from its bank SMS (with the actual amount). */
    @Builder.Default
    @Column(name = "auto_pay", nullable = false)
    private boolean autoPay = false;

    @Version
    @Builder.Default
    private Long version = 0L;
}
