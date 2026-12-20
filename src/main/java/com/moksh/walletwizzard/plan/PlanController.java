package com.moksh.walletwizzard.plan;

import com.moksh.walletwizzard.config.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.*;

/** Your plan, and turning a Google Play purchase into Pro. */
@RestController
@RequestMapping("/api/plan")
public class PlanController {

    public record PlayPurchase(@NotBlank String purchaseToken) {}
    public record PlanInfo(Plans.Status status, String accountTag) {}

    private final Plans plans;
    private final PlayBilling play;

    public PlanController(Plans plans, PlayBilling play) {
        this.plans = plans;
        this.play = play;
    }

    @GetMapping
    public PlanInfo get() {
        return new PlanInfo(plans.status(), PlayBilling.accountTag(TenantContext.getCurrentUser()));
    }

    /** The app calls this after a purchase (and on start, to restore): verified with Google, then Pro is on. */
    @PostMapping("/play")
    public PlanInfo verifyPlay(@Valid @RequestBody PlayPurchase p) {
        play.verify(TenantContext.getCurrentUser(), p.purchaseToken());
        return get();
    }
}
