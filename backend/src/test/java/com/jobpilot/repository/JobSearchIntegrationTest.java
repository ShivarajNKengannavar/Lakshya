package com.jobpilot.repository;

import com.jobpilot.entity.JobListing;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs against the real PostgreSQL used by CI: exercises the Flyway schema (Hibernate validates it on
 * startup) and the JPQL search query. Each test rolls back.
 */
@SpringBootTest
@Transactional
class JobSearchIntegrationTest {
 @Autowired JobRepository jobs;

 private JobListing job(String external,String title,String description,boolean saved){
  JobListing j=new JobListing();
  j.source="TEST";j.externalId=external;j.title=title;j.company="Acme";j.location="Remote";
  j.url="https://example.com/"+external;j.description=description;j.saved=saved;
  return jobs.save(j);
 }

 @Test void searchesInDatabaseAndReturnsOnlyASnippet(){
  // The database may already hold listings (e.g. a developer's local DB); measure relative to them.
  int savedBefore=jobs.search(true,false,"%%",Limit.of(10_000)).size();
  long savedCountBefore=jobs.countBySavedTrue();
  job("a","Java Developer","Spring Boot services. "+"x".repeat(5000),false);
  job("b","Designer","Figma and 100% remote work",true);
  jobs.flush();

  var java=jobs.search(false,true,"%spring boot services. xxxx%",Limit.of(10));
  assertEquals(1,java.size());
  assertEquals("Java Developer",java.getFirst().title());
  assertTrue(java.getFirst().snippet().length()<=220,"full description never leaves the database");

  // A literal % must not act as a wildcard.
  assertTrue(jobs.search(false,true,"%100!%%",Limit.of(10_000)).stream().anyMatch(j->j.title().equals("Designer")));
  assertTrue(jobs.search(false,true,"%1!%%",Limit.of(10_000)).stream().noneMatch(j->j.title().equals("Designer")));

  assertEquals(savedBefore+1,jobs.search(true,false,"%%",Limit.of(10_000)).size(),"saved filter");
  assertEquals(1,jobs.search(false,false,"%%",Limit.of(1)).size(),"limit applied");
  assertEquals(savedCountBefore+1,jobs.countBySavedTrue());
 }
}
