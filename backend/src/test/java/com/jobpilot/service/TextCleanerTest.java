package com.jobpilot.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class TextCleanerTest {
 @Test void decodesEntitiesSeenInRealListings(){
  assertEquals("Video Products R&D team",TextCleaner.html("Video Products R&amp;D team"));
  assertEquals("Don't — it's \"great\"",TextCleaner.html("Don&#39;t &mdash; it&rsquo;s &quot;great&quot;").replace('’','\''));
 }
 @Test void handlesGreenhouseEscapedMarkup(){
  String greenhouse="&lt;p&gt;Join our R&amp;amp;D team.&lt;/p&gt;&lt;ul&gt;&lt;li&gt;Java&lt;/li&gt;&lt;li&gt;SQL&lt;/li&gt;&lt;/ul&gt;";
  assertEquals("Join our R&D team.\n\n• Java\n• SQL",TextCleaner.html(greenhouse));
 }
 @Test void keepsParagraphsAndDropsScripts(){
  String html="<h2>About</h2><p>First&nbsp;para</p><script>alert(1)</script><p>Second<br>line</p>";
  assertEquals("About\nFirst para\n\nSecond\nline",TextCleaner.html(html));
 }
 @Test void collapsesBlankLines(){
  assertEquals("a\n\nb",TextCleaner.html("<p>a</p><p></p><p></p><p>b</p>"));
 }
 @Test void inlineTextIsSingleLine(){
  assertEquals("R&D Engineer",TextCleaner.inline("R&amp;amp;D <b>Engineer</b>\n"));
  assertEquals("a < b",TextCleaner.inline("a &lt; b"));
  assertEquals("",TextCleaner.inline(null));
  assertEquals("",TextCleaner.html("   "));
 }
}
