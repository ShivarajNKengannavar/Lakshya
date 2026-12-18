package com.jobpilot.service;

import org.springframework.web.util.HtmlUtils;
import java.util.regex.Pattern;

/**
 * Turns provider HTML into readable plain text. Providers differ: Himalayas sends HTML, Greenhouse sends
 * HTML that is itself entity-escaped ("&lt;p&gt;R&amp;amp;D&lt;/p&gt;"), Lever sends plain text with entities.
 */
public final class TextCleaner {
 private static final Pattern ESCAPED_MARKUP=Pattern.compile("&lt;/?[a-zA-Z]");
 private static final Pattern SCRIPT_STYLE=Pattern.compile("(?is)<(script|style)\\b.*?</\\1\\s*>");
 /** Block ends become a blank line (paragraph break). */
 private static final Pattern PARAGRAPH_END=Pattern.compile("(?i)<\\s*(/p|/div|/section|/ul|/ol)\\b[^>]*>");
 /** Headings, rows and explicit breaks become a single newline. List items get theirs from LIST_ITEM. */
 private static final Pattern LINE_BREAK=Pattern.compile("(?i)<\\s*(br|/h[1-6]|/tr)\\b[^>]*>");
 private static final Pattern LIST_ITEM=Pattern.compile("(?i)<\\s*li\\b[^>]*>");
 private static final Pattern TAG=Pattern.compile("<[^>]*>");
 private static final Pattern SPACES=Pattern.compile("[ \\t\\x0B\\f\\r\\u00A0]+");
 private static final Pattern BLANK_LINES=Pattern.compile("\\n{3,}");
 private TextCleaner(){}

 /** Multi-line description text: paragraphs and list items keep their line breaks. */
 public static String html(String raw){
  if(raw==null||raw.isBlank())return "";
  String s=raw;
  if(ESCAPED_MARKUP.matcher(s).find())s=HtmlUtils.htmlUnescape(s);
  s=SCRIPT_STYLE.matcher(s).replaceAll(" ");
  s=PARAGRAPH_END.matcher(s).replaceAll("\n\n");
  s=LINE_BREAK.matcher(s).replaceAll("\n");
  s=LIST_ITEM.matcher(s).replaceAll("\n• ");
  s=TAG.matcher(s).replaceAll(" ");
  s=HtmlUtils.htmlUnescape(s);
  s=SPACES.matcher(s).replaceAll(" ");
  StringBuilder out=new StringBuilder(s.length());
  for(String line:s.split("\n",-1))out.append(line.strip()).append('\n');
  return BLANK_LINES.matcher(out.toString()).replaceAll("\n\n").strip();
 }

 /** Single-line text such as titles and company names. */
 public static String inline(String raw){
  if(raw==null||raw.isBlank())return "";
  String s=HtmlUtils.htmlUnescape(TAG.matcher(HtmlUtils.htmlUnescape(raw)).replaceAll(" "));
  return s.replaceAll("[\\s\\u00A0]+"," ").strip();
 }
}
