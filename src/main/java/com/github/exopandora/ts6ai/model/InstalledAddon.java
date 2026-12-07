package com.github.exopandora.ts6ai.model;

import org.semver4j.Semver;

import java.util.Map;
import java.util.Set;

public class InstalledAddon {
	private final String id;
	private final String name;
	private final Semver version;
	private final int startIndex;
	private final int endIndex;
	private final Map<String, Set<String>> csp;
	
	public InstalledAddon(String id, String name, Semver version, int startIndex, int endIndex, Map<String, Set<String>> csp) {
		this.name = name;
		this.id = id;
		this.version = version;
		this.startIndex = startIndex;
		this.endIndex = endIndex;
		this.csp = csp;
	}
	
	public String getId() {
		return this.id;
	}
	
	public String getName() {
		return this.name;
	}
	
	public Semver getVersion() {
		return this.version;
	}
	
	public int getStartIndex() {
		return this.startIndex;
	}
	
	public int getEndIndex() {
		return this.endIndex;
	}
	
	public Map<String, Set<String>> getCSP() {
		return this.csp;
	}
	
	@Override
	public String toString() {
		return this.name + " (" + this.version + ")";
	}
}
