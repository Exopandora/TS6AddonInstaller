package com.github.exopandora.ts6ai.model;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.stream.Collectors;

public class ContentSecurityPolicy {
	public static final String SCRIPT_SRC = "script-src";
	
	public static Map<String, Set<String>> parse(String csp) {
		Map<String, Set<String>> result = new LinkedHashMap<String, Set<String>>();
		for(String kv : csp.split(";")) {
			String trimmedKv = kv.trim();
			if(trimmedKv.isEmpty()) {
				continue;
			}
			String[] keyValue = trimmedKv.split("\\s+", 2);
			Set<String> values = new LinkedHashSet<String>();
			for(String value : keyValue[1].split("\\s+")) {
				String trimmedValue = value.trim();
				if(!value.isEmpty()) {
					values.add(trimmedValue);
				}
			}
			result.put(keyValue[0].trim(), values);
		}
		return result;
	}
	
	public static String serialize(Map<String, Set<String>> csp) {
		return csp.entrySet().stream()
			.filter(entry -> !entry.getValue().isEmpty())
			.map(entry -> entry.getKey() + " " + String.join(" ", entry.getValue()))
			.collect(Collectors.joining("; "));
	}
	
	public static String appendEntries(String csp, Map<String, Set<String>> entries) {
		Map<String, Set<String>> parsedCSP = ContentSecurityPolicy.parse(csp);
		appendEntries(parsedCSP, entries);
		return ContentSecurityPolicy.serialize(parsedCSP);
	}
	
	public static void appendEntries(Map<String, Set<String>> csp, Map<String, Set<String>> entries) {
		for(Entry<String, Set<String>> entry : entries.entrySet()) {
			csp.compute(entry.getKey(), (key, value) -> {
				if(value == null) {
					return new LinkedHashSet<String>(entry.getValue());
				} else {
					value.addAll(entry.getValue());
					return value;
				}
			});
		}
	}
	
	public static String removeEntries(String csp, Map<String, Set<String>> entries) {
		Map<String, Set<String>> parsedCSP = ContentSecurityPolicy.parse(csp);
		removeEntries(parsedCSP, entries);
		return ContentSecurityPolicy.serialize(parsedCSP);
	}
	
	public static void removeEntries(Map<String, Set<String>> csp, Map<String, Set<String>> entries) {
		for(Entry<String, Set<String>> entry : entries.entrySet()) {
			csp.compute(entry.getKey(), (k, v) -> {
				if(v == null) {
					return new LinkedHashSet<String>(entry.getValue());
				} else {
					v.removeAll(entry.getValue());
					return v;
				}
			});
		}
	}
}
