package com.github.exopandora.ts6ai.model;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class ContentSecurityPolicy {
	private static Map<String, Set<String>> parse(String csp) {
		Map<String, Set<String>> result = new LinkedHashMap<String, Set<String>>();
		for (String kv : csp.split(";")) {
			String trimmedKv = kv.trim();
			if (trimmedKv.isEmpty()) {
				continue;
			}
			String[] keyValue = trimmedKv.split("\\s+", 2);
			Set<String> values = new LinkedHashSet<String>();
			for (String value : keyValue[1].split("\\s+")) {
				String trimmedValue = value.trim();
				if (!value.isEmpty()) {
					values.add(trimmedValue);
				}
			}
			result.put(keyValue[0].trim(), values);
		}
		return result;
	}
	
	private static String serialize(Map<String, Set<String>> csp) {
		return csp.entrySet().stream()
			.filter(entry -> !entry.getValue().isEmpty())
			.map(entry -> entry.getKey() + " " + String.join(" ", entry.getValue()))
			.collect(Collectors.joining("; "));
	}
	
	public static String appendEntries(String csp, String key, Set<String> scriptHashes) {
		Map<String, Set<String>> parsedCSP = ContentSecurityPolicy.parse(csp);
		Set<String> scriptSrcPolicy = parsedCSP.computeIfAbsent(key, k -> new LinkedHashSet<String>());
		for (String hash : scriptHashes) {
			scriptSrcPolicy.add("'" + hash + "'");
		}
		return ContentSecurityPolicy.serialize(parsedCSP);
	}
	
	public static String removeEntries(String csp, String key, Set<String> scriptHashes) {
		Map<String, Set<String>> parsedCSP = ContentSecurityPolicy.parse(csp);
		Set<String> scriptSrcPolicy = parsedCSP.computeIfAbsent(key, k -> new LinkedHashSet<String>());
		for (String hash : scriptHashes) {
			scriptSrcPolicy.remove("'" + hash + "'");
		}
		return ContentSecurityPolicy.serialize(parsedCSP);
	}
}
