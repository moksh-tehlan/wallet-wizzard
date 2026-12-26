package com.moksh.walletwizzard.reporting;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HealthScorePointsTest {

    @Test
    void spendingMoreThanYouEarnGivesZeroNotNegative() {
        assertThat(ReportingService.savingsRatePoints(-180.0)).isZero();
        assertThat(ReportingService.savingsRatePoints(15.0)).isEqualTo(17);
        assertThat(ReportingService.savingsRatePoints(60.0)).isEqualTo(35);
    }

    @Test
    void overdrawnCashGivesZeroEmergencyPoints() {
        assertThat(ReportingService.emergencyFundPoints(-2.5)).isZero();
        assertThat(ReportingService.emergencyFundPoints(3.0)).isEqualTo(20);
        assertThat(ReportingService.emergencyFundPoints(12.0)).isEqualTo(40);
    }

    @Test
    void debtPointsStayInRange() {
        assertThat(ReportingService.debtPoints(0.0)).isEqualTo(25);
        assertThat(ReportingService.debtPoints(120.0)).isZero();
        assertThat(ReportingService.debtPoints(-5.0)).isEqualTo(25); // a negative ratio (refund-heavy month) can't add points
        assertThat(ReportingService.debtPoints(null)).isZero();
    }
}
