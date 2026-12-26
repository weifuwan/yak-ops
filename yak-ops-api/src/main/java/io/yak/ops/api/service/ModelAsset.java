package io.yak.ops.api.service;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ModelAsset {
    TABLE("dimension-table", "DIMENSION_TABLE"),
    ATOM("atom-indicator", "ATOM_INDICATOR"),
    DERIVED("derivative-indicator", "DERIVATIVE_INDICATOR"),
    COMPOSITE("compose-indicator", "COMPOSE_INDICATOR"),
    MODIFIER("modifier", "MODIFIER"),
    PERIOD("time-period", "TIME_PERIOD");

    private final String resource;
    private final String versionType;
}
