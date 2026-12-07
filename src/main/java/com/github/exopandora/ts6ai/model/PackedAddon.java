package com.github.exopandora.ts6ai.model;

import java.util.Map;
import java.util.Set;

public record PackedAddon(String html, Map<String, Set<String>> csp) {
}
