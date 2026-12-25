package com.lakshya.service;

import com.lakshya.controller.ContactController;
import com.lakshya.entity.*;
import com.lakshya.repository.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ContactServiceTest {

 @Test void csvHandlesQuotesCommasLineBreaksAndBom() {
  String csv = "\uFEFFName,Note\r\n\"Rao, Asha\",\"said \"\"hi\"\"\nthen left\"\r\n\r\nBen,plain\n";
  var rows = ContactService.parseCsv(csv);
  assertEquals(3, rows.size());
  assertEquals(List.of("Name", "Note"), rows.get(0));
  assertEquals(List.of("Rao, Asha", "said \"hi\"\nthen left"), rows.get(1));
  assertEquals(List.of("Ben", "plain"), rows.get(2));
 }

 @Test void apolloHeadersAreRecognised() {
  var header = List.of("First Name", "Email", "Company Name", "Company Phone Number", "Title", "Full Name", "Last Name",
    "Headline", "Seniority", "Email Status", "LinkedIn Link", "Personal Email", "Lead City", "Lead State", "Lead Country",
    "Company Website Full", "Company Website Short");
  var col = ContactService.columns(header);
  assertEquals(0, col.get("first")); assertEquals(1, col.get("email")); assertEquals(2, col.get("company"));
  assertEquals(4, col.get("title")); assertEquals(5, col.get("full")); assertEquals(10, col.get("linkedin"));
  assertEquals(12, col.get("city")); assertEquals(16, col.get("website"));
  assertFalse(col.containsValue(3), "the phone column is never read");
  assertFalse(col.containsValue(11), "personal email is never read");
 }

 @Test void websiteGivesTheBoardName() {
  assertEquals("acko.com", ContactService.domain("www.acko.com", "Acko"));
  assertEquals("physicswallah.org", ContactService.domain("http://www.physicswallah.org/about", "PW"));
  assertEquals("name:pocketfm", ContactService.domain("", "Pocket FM Pvt Ltd"));
  assertEquals("acko", ContactService.stem("acko.com"));
  assertEquals("pocketfm", ContactService.stem("name:pocketfm"));
  var c = new TargetCompany("Acko", "acko.com");
  assertEquals("acko", ContactService.candidateSlugs(c).get(0));
 }

 @Test void onlyRealLinkedinLinksAreKept() {
  assertEquals("https://www.linkedin.com/in/asha", ContactService.linkedin("http://www.linkedin.com/in/asha"));
  assertEquals("https://linkedin.com/in/asha", ContactService.linkedin("linkedin.com/in/asha"));
  assertEquals("", ContactService.linkedin("https://evil.example/linkedin.com/in/asha"));
  assertEquals("", ContactService.linkedin("https://linkedin.com.evil.example/in/asha"));
 }

 @Test void companyMatchingUsesWholeWords() {
  var acko = new TargetCompany("Acko", "acko.com");
  assertTrue(ContactService.sameCompany("ACKO", acko));
  assertTrue(ContactService.sameCompany("ACKO General Insurance Pvt Ltd", acko));
  var matter = new TargetCompany("Matter", "matter.in");
  assertFalse(ContactService.sameCompany("Matterport", matter));
  var open = new TargetCompany("Open", "open.money");
  assertFalse(ContactService.sameCompany("OpenAI", open));
  assertTrue(ContactService.sameCompany("Open Financial Technologies", open));
  var pw = new TargetCompany("PhysicsWallah", "physicswallah.org");
  assertTrue(ContactService.sameCompany("Physics Wallah", pw));
  var pocket = new TargetCompany("Pocket FM", "pocketfm.com");
  assertTrue(ContactService.sameCompany("PocketFM", pocket));
  assertFalse(ContactService.sameCompany("", pocket));
 }

 @Test void recruitersComeFirst() {
  assertTrue(ContactService.hiringScore("Deputy Manager I - Talent Acquisition") > ContactService.hiringScore("Manager - HRBP"));
  assertTrue(ContactService.hiringScore("Senior Executive - Human Resources") > ContactService.hiringScore("Performance Marketing Manager"));
 }

 @Test void aBoardMustBelongToTheCompany() {
  var matter = new TargetCompany("Matter", "matter.in");
  var india = List.of(new DiscoveryService.Posting("1", "Engineer", "Ahmedabad, Gujarat", "u", "d"));
  var usa = List.of(new DiscoveryService.Posting("1", "Engineer", "San Francisco, CA", "u", "d"));
  assertTrue(ContactService.belongs(india, "matter", matter));
  assertTrue(ContactService.belongs(usa, "matter", matter), "own website name, long enough");
  var open = new TargetCompany("Open", "open.money");
  assertFalse(ContactService.belongs(usa, "open", open), "a short common word needs a job in India");
 }

 @Test void importKeepsOnlyWhatOutreachNeedsAndSkipsDuplicates() {
  var companies = mock(TargetCompanyRepository.class);
  var contacts = mock(RecruiterContactRepository.class);
  when(contacts.allEmails()).thenReturn(List.of("old@acko.com"));
  when(contacts.allLinkedin()).thenReturn(List.of());
  when(companies.findByDomain(any())).thenReturn(Optional.empty());
  when(companies.save(any())).thenAnswer(i -> { TargetCompany c = i.getArgument(0); c.id = (long) c.domain.hashCode(); return c; });
  var service = new ContactService(companies, contacts, mock(SourceRepository.class), mock(JobRepository.class),
    mock(ProfileRepository.class), mock(DiscoveryService.class));
  String csv = "First Name,Email,Company Name,Company Phone Number,Title,Full Name,LinkedIn Link,Personal Email,Lead City,Company Website Short\n"
   + "Sonal,sonal.gupta@matter.in,Matter,+91 99999 99999,Deputy Manager HR,Sonal Gupta,http://www.linkedin.com/in/sonal,sonal@gmail.com,Ahmedabad,www.matter.in\n"
   + "Old,old@acko.com,Acko,,HR,Old Person,,,Bengaluru,www.acko.com\n"
   + "Nobody,,NoReach,,HR,No Way,,,Pune,www.noreach.in\n"
   + "Manisha,manisha@loadshare.net,LoadShare Networks,,Talent Acquisition,Manisha M,,,Bengaluru,www.loadshare.net\n";
  var r = service.importCsv(csv);
  assertEquals(4, r.rows()); assertEquals(2, r.added()); assertEquals(1, r.duplicates()); assertEquals(1, r.skipped());
  assertEquals(2, r.newCompanies());
  @SuppressWarnings("unchecked") ArgumentCaptor<List<RecruiterContact>> saved = ArgumentCaptor.forClass(List.class);
  verify(contacts).saveAll(saved.capture());
  assertEquals(2, saved.getValue().size());
  RecruiterContact sonal = saved.getValue().get(0);
  assertEquals("Sonal Gupta", sonal.fullName); assertEquals("sonal.gupta@matter.in", sonal.email);
  assertEquals("https://www.linkedin.com/in/sonal", sonal.linkedinUrl); assertEquals("Ahmedabad", sonal.city);
  for (RecruiterContact p : saved.getValue()) {
   String all = p.fullName + p.firstName + p.title + p.email + p.linkedinUrl + p.city;
   assertFalse(all.contains("99999") || all.contains("gmail"), "no phone numbers or personal emails are stored");
  }
 }

 @Test void templateUsesOnlyTheRealProfile() {
  var person = new RecruiterContact(); person.fullName = "Sonal Gupta"; person.firstName = "Sonal";
  var job = new JobListing(); job.title = "Backend Engineer";
  var me = new CandidateProfile(); me.name = "Ravi Kumar"; me.skills = "Java, Spring Boot, PostgreSQL, Docker, AWS"; me.yearsExperience = "2";
  String text = ContactController.template(person, "Matter", job, me);
  assertTrue(text.startsWith("Hi Sonal,"));
  assertTrue(text.contains("Backend Engineer opening at Matter"));
  assertTrue(text.contains("Java, Spring Boot, PostgreSQL, Docker."), text);
  assertTrue(text.contains("2 years of experience"));
  assertTrue(text.endsWith("Ravi Kumar"));
  assertFalse(text.contains("AWS"), "at most four skills");
 }
}
