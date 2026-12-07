package com.github.exopandora.ts6ai.model;

import com.github.exopandora.ts6ai.util.IOUtils;
import com.github.exopandora.ts6ai.util.OS;
import com.github.exopandora.ts6ai.util.Util;
import org.semver4j.Semver;
import org.semver4j.range.RangeList;
import tools.jackson.core.type.TypeReference;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.github.exopandora.ts6ai.TS6AddonInstaller.VERSION;
import static com.github.exopandora.ts6ai.util.OS.MAC_OS;
import static com.github.exopandora.ts6ai.util.Util.OBJECT_MAPPER;

public class Installer {
	private static final int CURRENT_SCHEMA_VERSION = 4;
	private static final Pattern ADDON_START_REGEX = Pattern.compile("<!-- ADDON_START v(\\d+) ([A-Za-z_0-9]+) ([^ ]+) \"(.+?)\" ([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}) (?:\"(.+?)\" )?-->");
	private static final String CLIENT_UI_PATH = "/html/client_ui/";
	private static final String ADDON_DEFINITION_FILE_NAME = "addon.json";
	private static final String INDEX = "index.html";
	private static final String CSP_DECLARATION_START = "<meta http-equiv=\"Content-Security-Policy\" content=\"";
	
	public static Optional<Addon> install(IAddonSource addonSource, String installDir, boolean devMode, ConflictHandler conflictHandler) throws Exception {
		Semver ts6version = VersionIndex.findTeamSpeakVersion(installDir, OS.getOrThrow());
		addonSource.open();
		String addonJsonPath = findAddonJsonPath(addonSource);
		Addon addon;
		try {
			String addonJson = addonSource.read(addonJsonPath);
			addon = OBJECT_MAPPER.readValue(addonJson, Addon.class);
		} catch(Exception e) {
			throw new Exception("Addon does not contain a valid " + ADDON_DEFINITION_FILE_NAME, e);
		}
		if(addon.getTeamSpeakVersion().isPresent()) {
			RangeList requirement = addon.getTeamSpeakVersion().get();
			if(!ts6version.satisfies(requirement) && !devMode) {
				throw new Exception("Addon " + addon.getName() + " requires TeamSpeak version " + requirement);
			}
		}
		if(addon.getInstallerVersion().isPresent()) {
			RangeList requirement = addon.getInstallerVersion().get();
			if(!new Semver(VERSION).satisfies(requirement) && !devMode) {
				throw new Exception("Addon " + addon.getName() + " requires installer version " + requirement);
			}
		}
		try {
			String addonRoot = addonJsonPath.substring(0, addonJsonPath.length() - ADDON_DEFINITION_FILE_NAME.length());
			String injectionString = addonSource.read(addonRoot + addon.getInject());
			File indexPath = new File(installDir, resolveTeamSpeakResources(OS.getOrThrow()) + INDEX);
			String index = IOUtils.readFile(indexPath);
			List<InstalledAddon> installedAddons = findInstalledAddons(index);
			List<InstalledAddon> removedAddons = new ArrayList<InstalledAddon>();
			for(InstalledAddon installedAddon : installedAddons) {
				if(installedAddon.getId().equals(addon.getId())) {
					int comparison = installedAddon.getVersion().compareTo(addon.getVersion());
					if(!conflictHandler.resolve(addon, installedAddon, comparison)) {
						return Optional.empty();
					}
					index = removeAddonFromIndex(index, installedAddon);
					removedAddons.add(installedAddon);
				}
			}
			if(!removedAddons.isEmpty()) {
				installedAddons = updateInstalledAddonsList(installedAddons, removedAddons);
			}
			PackedAddon packedAddon = Packer.pack(addon, injectionString, addonSource, addonRoot);
			String wrappedAddon = wrapAddonInject(packedAddon, addon, UUID.randomUUID());
			index = addon.getInjectAt().inject(index, wrappedAddon, addon.getInjectionPoint(), installedAddons);
			Optional<String> csp = findContentSecurityPolicy(index);
			if(csp.isPresent()) {
				index = index.replace(csp.get(), ContentSecurityPolicy.appendEntries(csp.get(), packedAddon.csp()));
			}
			Signer.unsign(installDir);
			Patcher.patch(installDir, ts6version, !devMode);
			IOUtils.writeFile(indexPath, index);
			Signer.sign(installDir);
		} catch(Exception e) {
			throw new Exception("Error during installation:\n" + e.getMessage(), e);
		}
		return Optional.of(addon);
	}
	
	private static List<InstalledAddon> updateInstalledAddonsList(List<InstalledAddon> installedAddons, List<InstalledAddon> removedAddons) {
		List<InstalledAddon> result = new ArrayList<InstalledAddon>();
		int offset = 0;
		for(InstalledAddon installedAddon : installedAddons) {
			if(removedAddons.contains(installedAddon)) {
				offset += installedAddon.getEndIndex() - installedAddon.getStartIndex();
			} else if(offset > 0) {
				int startIndex = installedAddon.getStartIndex() - offset;
				int endIndex = installedAddon.getEndIndex() - offset;
				result.add(
					new InstalledAddon(
						installedAddon.getId(),
						installedAddon.getName(),
						installedAddon.getVersion(),
						startIndex,
						endIndex,
						installedAddon.getCSP()
					)
				);
			} else {
				result.add(installedAddon);
			}
		}
		return result;
	}
	
	public static void uninstall(InstalledAddon addon, String installDir) throws Exception {
		File indexPath = new File(installDir, resolveTeamSpeakResources(OS.getOrThrow()) + INDEX);
		String index = IOUtils.readFile(indexPath);
		Map<String, Set<String>> requiredHashes = new HashMap<String, Set<String>>();
		for(InstalledAddon installedAddon : findInstalledAddons(index)) {
			if(!installedAddon.getId().equals(addon.getId())) {
				ContentSecurityPolicy.appendEntries(requiredHashes, installedAddon.getCSP());
			}
		}
		Map<String, Set<String>> hashesToRemove = new HashMap<String, Set<String>>();
		for(Entry<String, Set<String>> entry : addon.getCSP().entrySet()) {
			Set<String> hashes = new HashSet<String>(entry.getValue());
			if(requiredHashes.containsKey(entry.getKey())) {
				hashes.removeAll(requiredHashes.get(entry.getKey()));
			}
			if(!hashes.isEmpty()) {
				hashesToRemove.put(entry.getKey(), hashes);
			}
		}
		index = removeAddonFromIndex(index, addon);
		Optional<String> csp = findContentSecurityPolicy(index);
		if(csp.isPresent()) {
			index = index.replace(csp.get(), ContentSecurityPolicy.removeEntries(csp.get(), hashesToRemove));
		}
		Signer.unsign(installDir);
		IOUtils.writeFile(indexPath, index);
		Signer.sign(installDir);
	}
	
	private static String resolveTeamSpeakResources(OS os) {
		if(MAC_OS.equals(os)) {
			return "/Contents/Resources/" + CLIENT_UI_PATH;
		}
		return CLIENT_UI_PATH;
	}
	
	private static String findAddonJsonPath(IAddonSource addonSource) throws IOException {
		return addonSource.findFile(entry -> entry.endsWith(ADDON_DEFINITION_FILE_NAME))
			.orElseThrow(() -> new IOException("Could not find addon.json"));
	}
	
	public static void validateInstallationPath(String path, boolean checkWritePermission) throws Exception {
		File installDir = new File(path);
		if(!installDir.exists() || !installDir.isDirectory()) {
			throw new IOException("The installation directory does not exist");
		}
		File resourcesDir = new File(installDir, resolveTeamSpeakResources(OS.getOrThrow()));
		if(!resourcesDir.exists() || !resourcesDir.isDirectory()) {
			throw new IOException("Could not detect a valid TeamSpeak 6 installation in \"" + installDir + "\"");
		}
		if(checkWritePermission && !Files.isWritable(installDir.toPath())) {
			throw new IOException("Unable to modify current installation:\nMissing write permissions for \"" + installDir + "\"");
		}
	}
	
	private static String wrapAddonInject(PackedAddon packedAddon, Addon addon, UUID installId) {
		StringBuilder builder = new StringBuilder("<!-- ADDON_START v");
		builder.append(CURRENT_SCHEMA_VERSION);
		builder.append(" ");
		builder.append(addon.getId());
		builder.append(" ");
		builder.append(addon.getVersion());
		builder.append(" \"");
		builder.append(Base64.getEncoder().encodeToString(addon.getName().getBytes()));
		builder.append("\" ");
		builder.append(installId);
		builder.append(" \"");
		builder.append(Base64.getEncoder().encodeToString(ContentSecurityPolicy.serialize(packedAddon.csp()).getBytes()));
		builder.append("\" -->");
		builder.append(packedAddon.html());
		builder.append(addonEndStringV2(installId));
		return builder.toString();
	}
	
	private static String addonEndStringV2(UUID installId) {
		return "<!-- ADDON_END " + installId + " -->";
	}
	
	public static List<InstalledAddon> installedAddons(String installDir) throws Exception {
		File indexPath = new File(installDir, resolveTeamSpeakResources(OS.getOrThrow()) + INDEX);
		String index = IOUtils.readFile(indexPath);
		return findInstalledAddons(index);
	}
	
	private static List<InstalledAddon> findInstalledAddons(String index) {
		List<InstalledAddon> addons = new ArrayList<InstalledAddon>();
		Matcher matcher = ADDON_START_REGEX.matcher(index);
		while(matcher.find()) {
			try {
				int schemaVersion = Integer.parseInt(matcher.group(1));
				if(schemaVersion == 2) {
					String id = matcher.group(2);
					Semver version = new Semver(matcher.group(3));
					String name = new String(Base64.getDecoder().decode(matcher.group(4)));
					int startIndex = matcher.start();
					String addonEndString = addonEndStringV2(UUID.fromString(matcher.group(5)));
					int endIndex = index.indexOf(addonEndString, startIndex) + addonEndString.length();
					addons.add(new InstalledAddon(id, name, version, startIndex, endIndex, Collections.emptyMap()));
				} else if(schemaVersion == 3) {
					String id = matcher.group(2);
					Semver version = new Semver(matcher.group(3));
					String name = new String(Base64.getDecoder().decode(matcher.group(4)));
					int startIndex = matcher.start();
					String addonEndString = addonEndStringV2(UUID.fromString(matcher.group(5)));
					int endIndex = index.indexOf(addonEndString, startIndex) + addonEndString.length();
					Map<String, Set<String>> csp = new LinkedHashMap<String, Set<String>>();
					Set<String> scriptHashes = Arrays.stream(new String(Base64.getDecoder().decode(matcher.group(6))).split(" "))
						.map(hash -> "'" + hash + "'")
						.collect(Collectors.toSet());
					csp.put(ContentSecurityPolicy.SCRIPT_SRC, scriptHashes);
					addons.add(new InstalledAddon(id, name, version, startIndex, endIndex, csp));
				} else if(schemaVersion == 4) {
					String id = matcher.group(2);
					Semver version = new Semver(matcher.group(3));
					String name = new String(Base64.getDecoder().decode(matcher.group(4)));
					int startIndex = matcher.start();
					String addonEndString = addonEndStringV2(UUID.fromString(matcher.group(5)));
					int endIndex = index.indexOf(addonEndString, startIndex) + addonEndString.length();
					Map<String, Set<String>> scriptHashes = ContentSecurityPolicy.parse(
						new String(Base64.getDecoder().decode(matcher.group(6)))
					);
					addons.add(new InstalledAddon(id, name, version, startIndex, endIndex, scriptHashes));
				}
			} catch(Exception e) {
				e.printStackTrace();
			}
		}
		return addons;
	}
	
	public static List<Entry<Semver, String>> loadVersions(URL versionUrl) throws IOException {
		Map<Semver, String> versionMap = OBJECT_MAPPER.readValue(versionUrl.openStream(), new TypeReference<Map<Semver, String>>() {});
		List<Entry<Semver, String>> versions = new ArrayList<Entry<Semver, String>>(versionMap.entrySet());
		versions.sort(Entry.comparingByKey(Comparator.reverseOrder()));
		return versions;
	}
	
	private static String removeAddonFromIndex(String index, InstalledAddon installedAddon) {
		return index.substring(0, installedAddon.getStartIndex()) + index.substring(installedAddon.getEndIndex());
	}
	
	private static Optional<String> findContentSecurityPolicy(String index) {
		List<InstalledAddon> installedAddons = findInstalledAddons(index);
		int startIndex = index.indexOf(CSP_DECLARATION_START);
		while(startIndex != -1 && startIndex + 1 < index.length()) {
			if(!Util.isInsideAddonRegion(startIndex, installedAddons)) {
				int endIndex = index.indexOf("\">", startIndex + CSP_DECLARATION_START.length());
				if(endIndex != -1) {
					return Optional.of(index.substring(startIndex + CSP_DECLARATION_START.length(), endIndex));
				}
			}
		}
		return Optional.empty();
	}
	
	public interface ConflictHandler {
		boolean resolve(Addon addon, InstalledAddon installedAddon, int compareResult);
	}
}
