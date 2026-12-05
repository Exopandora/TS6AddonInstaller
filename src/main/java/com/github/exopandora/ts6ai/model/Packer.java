package com.github.exopandora.ts6ai.model;

import com.github.exopandora.ts6ai.util.IOUtils;
import com.github.exopandora.ts6ai.util.Util;
import org.dom4j.Attribute;
import org.dom4j.Document;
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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class Packer {
	private static final String NODE_SCRIPT = "script";
	private static final String NODE_STYLE = "style";
	private static final String NODE_LINK = "link";
	private static final String SRC_ATTRIBUTE = "src";
	private static final String HREF_ATTRIBUTE = "href";
	private static final Map<String, String> NODE_TO_ATTRIBUTE = new HashMap<String, String>();
	
	static {
		NODE_TO_ATTRIBUTE.put(NODE_SCRIPT, SRC_ATTRIBUTE);
		NODE_TO_ATTRIBUTE.put(NODE_STYLE, SRC_ATTRIBUTE);
		NODE_TO_ATTRIBUTE.put(NODE_LINK, HREF_ATTRIBUTE);
	}
	
	public static PackedAddon pack(Addon addon, String injectionString, IAddonSource source, String addonRoot) throws Exception {
		SAXReader reader = new SAXReader();
		Document document = reader.read(new StringReader("<addon>" + injectionString + "</addon>"));
		Element root = document.getRootElement();
		Set<String> scriptHashes = new HashSet<String>();
		pack(root, source, addonRoot, addon.getSources(), scriptHashes);
		try(XMLWriter writer = new XMLWriter()) {
			writer.setEscapeText(false);
			StringWriter output = new StringWriter();
			writer.setWriter(output);
			for(Element element : root.elements()) {
				writer.write(element);
			}
			return new PackedAddon(output.toString(), scriptHashes);
		}
	}
	
	private static void pack(Element element, IAddonSource source, String addonRoot, String sources, Set<String> scriptHashes) throws IOException {
		if(NODE_TO_ATTRIBUTE.containsKey(element.getName())) {
			Attribute src = element.attribute(NODE_TO_ATTRIBUTE.get(element.getName()));
			if(src != null) {
				if(src.getValue().startsWith(sources)) {
					String data = source.read(addonRoot + src.getValue());
					element.remove(src);
					element.setText(data);
				} else if(src.getValue().startsWith("https://") || src.getValue().startsWith("http://")) {
					try {
						URL url = new URI(src.getValue()).toURL();
						URLConnection connection = url.openConnection();
						InputStream inputStream = connection.getInputStream();
						String data = IOUtils.toString(inputStream);
						element.remove(src);
						element.setText(data);
					} catch(Exception e) {
						throw new IOException("Could not download dependency \"" + src.getValue() + "\" (" + e.getMessage() + ")");
					}
				}
			}
		}
		if(NODE_SCRIPT.equals(element.getName())) {
			// Workaround to create <script></script> instead of <script/>
			if (!element.hasContent()) {
				element.setText("");
			}
			scriptHashes.add(computeElementHash(element));
		}
		for(Element child : element.elements()) {
			pack(child, source, addonRoot, sources, scriptHashes);
		}
	}
	
	private static String computeElementHash(Element element) {
		String contents = element.getText();
		String hash = Base64.getEncoder().encodeToString(Util.sha256(contents));
		return "sha256-" + hash;
	}
}
