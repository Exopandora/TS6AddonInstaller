package com.github.exopandora.ts6ai.model;

import com.github.exopandora.ts6ai.util.IOUtils;
import com.github.exopandora.ts6ai.util.Util;
import org.dom4j.Attribute;
import org.dom4j.Document;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.dom4j.io.SAXReader;
import org.dom4j.io.XMLWriter;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class Packer {
	private static final String NODE_SCRIPT = "script";
	private static final String NODE_STYLE = "style";
	private static final String NODE_LINK = "link";
	private static final String SRC_ATTRIBUTE = "src";
	private static final String HREF_ATTRIBUTE = "href";
	private static final String STYLESHEET = "stylesheet";
	private static final String REL_ATTRIBUTE = "rel";
	private static final String HTTPS_PROTOCOL = "https://";
	private static final String HTTP_PROTOCOL = "http://";
	
	public static PackedAddon pack(Addon addon, String injectionString, IAddonSource source, String addonRoot) throws Exception {
		SAXReader reader = new SAXReader();
		Document document = reader.read(new StringReader("<addon>" + injectionString + "</addon>"));
		Map<String, Set<String>> csp = new HashMap<String, Set<String>>();
		Element packed = DocumentHelper.createElement("addon");
		for(Element element : document.getRootElement().elements()) {
			packElement(packed, element, source, addonRoot, addon.getSources(), csp);
		}
		try(XMLWriter writer = new XMLWriter()) {
			writer.setEscapeText(false);
			StringWriter output = new StringWriter();
			writer.setWriter(output);
			for(Element element : packed.elements()) {
				writer.write(element);
			}
			return new PackedAddon(output.toString(), csp);
		}
	}
	
	private static void packElement(
		Element root,
		Element element,
		IAddonSource source,
		String addonRoot,
		String sources,
		Map<String, Set<String>> csp
	) throws IOException {
		Element packed = element;
		if(NODE_SCRIPT.equals(element.getName()) || NODE_STYLE.equals(element.getName())) {
			Attribute src = element.attribute(SRC_ATTRIBUTE);
			if(src != null) {
				Optional<String> data = findContents(source, addonRoot, sources, src);
				if(data.isPresent()) {
					element.remove(src);
					element.setText(data.get());
				}
			}
			if(NODE_SCRIPT.equals(packed.getName())) {
				// Workaround to create <script></script> instead of <script/>
				if(!packed.hasContent()) {
					packed.setText("");
				}
			}
			addElementToCSP(packed, ContentSecurityPolicy.SCRIPT_SRC, csp);
		} else if (NODE_LINK.equals(element.getName())) {
			if (STYLESHEET.equals(element.attributeValue(REL_ATTRIBUTE))) {
				Attribute href = element.attribute(HREF_ATTRIBUTE);
				if(href != null) {
					Optional<String> data = findContents(source, addonRoot, sources, href);
					if(data.isPresent()) {
						element.detach();
						packed = DocumentHelper.createElement(NODE_STYLE);
						for(Element child : element.elements()) {
							packed.add(child.detach());
						}
						packed.setText(data.get());
					}
				}
			}
		}
		root.add(packed.detach());
		for(Element child : packed.elements()) {
			packElement(packed, child, source, addonRoot, sources, csp);
		}
	}
	
	private static Optional<String> findContents(IAddonSource source, String addonRoot, String sources, Attribute src) throws IOException {
		if(src.getValue().startsWith(sources)) {
			return Optional.of(source.read(addonRoot + src.getValue()));
		} else if(src.getValue().startsWith(HTTPS_PROTOCOL) || src.getValue().startsWith(HTTP_PROTOCOL)) {
			try {
				URL url = new URI(src.getValue()).toURL();
				URLConnection connection = url.openConnection();
				InputStream inputStream = connection.getInputStream();
				return Optional.of(IOUtils.toString(inputStream));
			} catch(Exception e) {
				throw new IOException("Could not download dependency \"" + src.getValue() + "\" (" + e.getMessage() + ")");
			}
		}
		return Optional.empty();
	}
	
	private static void addElementToCSP(Element element, String key, Map<String, Set<String>> elementHashes) {
		Set<String> hashes = elementHashes.computeIfAbsent(key, k -> new LinkedHashSet<String>());
		String contents = element.getText();
		String hash = "'sha256-" + Base64.getEncoder().encodeToString(Util.sha256(contents)) + "'";
		hashes.add(hash);
	}
}
