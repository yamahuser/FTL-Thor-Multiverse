package ftl.browser;

import android.util.Xml;
import java.io.StringReader;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.regex.Pattern;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

/**
 * XML into JDOM the way the browser build does it (DOMParser, then a walk that keeps elements, attributes other than
 * xmlns declarations and text/CDATA): Android's pull parser here, with DTDs and entity declarations refused.
 */
public final class BrowserXml {
    private static final Pattern DECLARATIONS = Pattern.compile("<!DOCTYPE|<!ENTITY", Pattern.CASE_INSENSITIVE);

    private BrowserXml() {
    }

    /** DOM's localName: a prefixed name without its prefix. */
    private static String local(String name) {
        int colon = name.indexOf(':');
        return colon < 0 ? name : name.substring(colon + 1);
    }

    public static Document parse(String text) {
        return parse(text, false);
    }

    /**
     * A game data file, which the engine keeps for as long as it uses any element of it (Multiverse's are millions of
     * objects). Equal names, values and texts share one string, and the line breaks and indentation between elements
     * are left out: rapidxml makes no node of them either. An element without child elements keeps its text as it is.
     */
    public static Document parseData(String text) {
        return parse(text, true);
    }

    private static String shared(HashMap<String, String> pool, String s) {
        if (pool == null || s == null) return s;
        String known = pool.putIfAbsent(s, s);
        return known == null ? s : known;
    }

    private static boolean layout(String s) {
        boolean line = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') line = true;
            else if (c != ' ' && c != '\t' && c != '\r') return false;
        }
        return line;
    }

    private static Document parse(String text, boolean data) {
        if (DECLARATIONS.matcher(text).find()) throw new IllegalArgumentException("XML declarations forbidden");
        try {
            XmlPullParser p = Xml.newPullParser();
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            p.setInput(new StringReader(text));
            ArrayDeque<Element> stack = new ArrayDeque<>();
            Element root = null;
            HashMap<String, String> pool = data ? new HashMap<>() : null;
            // Data only: layout before the first child element, kept if none follows.
            String held = null;
            for (int event = p.next(); event != XmlPullParser.END_DOCUMENT; event = p.next()) {
                if (event == XmlPullParser.START_TAG) {
                    Element e = new Element(shared(pool, local(p.getName())));
                    for (int i = 0; i < p.getAttributeCount(); i++) {
                        String a = p.getAttributeName(i);
                        if (!a.startsWith("xmlns")) e.setAttribute(shared(pool, a), shared(pool, p.getAttributeValue(i)));
                    }
                    if (stack.isEmpty()) root = e;
                    else stack.peek().addContent(e);
                    stack.push(e);
                    held = null;
                } else if (event == XmlPullParser.END_TAG) {
                    Element e = stack.pop();
                    if (held != null) e.addContent(held);
                    held = null;
                } else if (event == XmlPullParser.TEXT && !stack.isEmpty()) {
                    Element e = stack.peek();
                    String t = shared(pool, p.getText());
                    if (!data || !layout(t)) {
                        if (held != null) e.addContent(held);
                        held = null;
                        e.addContent(t);
                    } else if (e.getContentSize() == 0) {
                        held = held == null ? t : held + t;
                    } else if (e.getContent(e.getContentSize() - 1) instanceof org.jdom2.Text) {
                        e.addContent(t);
                    }
                }
            }
            if (root == null) throw new IllegalArgumentException("XML document has no root element");
            return new Document(root);
        } catch (XmlPullParserException | java.io.IOException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    public static String write(Document d) {
        return new XMLOutputter(Format.getRawFormat()).outputString(d);
    }
}
