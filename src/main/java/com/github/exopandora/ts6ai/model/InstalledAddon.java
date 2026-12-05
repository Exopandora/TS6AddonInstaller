package com.github.exopandora.ts6ai.model;

import org.semver4j.Semver;

import java.util.Collections;
import java.util.Set;

public class InstalledAddon {
	private final String id;
	private final String name;
	private final Semver version;
	private final int startIndex;
	private final int endIndex;
	private final Set<String> scriptHashes;
	
	public InstalledAddon(String id, String name, Semver version, int startIndex, int endIndex, Set<String> scriptHashes) {
		this.name = name;
		this.id = id;
		this.version = version;
		this.startIndex = startIndex;
		this.endIndex = endIndex;
		this.scriptHashes = Collections.unmodifiableSet(scriptHashes);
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
	
	public Set<String> getScriptHashes() {
		return this.scriptHashes;
	}
	
	@Override
	public String toString() {
		return this.name + " (" + this.version + ")";
	}
}
