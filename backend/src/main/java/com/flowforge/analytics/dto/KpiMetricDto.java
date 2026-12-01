package com.flowforge.analytics.dto;

public record KpiMetricDto(
    String key,
    String label,
    double value,
    double previousValue,
    Double changePercent,
    String trend,
    String unit,
    String tooltip
) {
    public static KpiMetricDto of(
        String key,
        String label,
        double value,
        double previousValue,
        String unit,
        String tooltip
    ) {
        Double changePct;
        String trend;
        if (previousValue == 0.0) {
            changePct = value == 0.0 ? 0.0 : null;
            trend = value > 0.0 ? "UP" : "FLAT";
        } else {
            double raw = ((value - previousValue) / previousValue) * 100.0;
            changePct = Math.round(raw * 10.0) / 10.0;
            trend = changePct > 0.5 ? "UP" : (changePct < -0.5 ? "DOWN" : "FLAT");
        }
        return new KpiMetricDto(
            key,
            label,
            Math.round(value * 100.0) / 100.0,
            Math.round(previousValue * 100.0) / 100.0,
            changePct,
            trend,
            unit,
            tooltip
        );
    }
}
