package com.lakshya.service;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ResumeServiceTest {
 private static ResumeService.Candidate c(long id,String label,String text){return new ResumeService.Candidate(id,label,"r.pdf",text,Instant.now());}
 private final List<ResumeService.Candidate> all=List.of(
   c(0,"Main résumé","Java Spring Boot REST APIs PostgreSQL"),
   c(5,"Frontend React","React TypeScript CSS Vite accessibility"),
   c(6,"Data","Python pandas SQL Airflow dbt"));

 @Test void picksTheResumeThatMatchesTheJob(){
  assertEquals(5,ResumeService.best(all,"Frontend Engineer (React)","Build UIs in React and TypeScript.","Java, React, TypeScript, Python").id());
  assertEquals(6,ResumeService.best(all,"Data Engineer","Pipelines in Python and Airflow.","Java, React, TypeScript, Python, Airflow").id());
  assertEquals(0,ResumeService.best(all,"Backend Java Developer","Spring Boot services on PostgreSQL.","Java, Spring Boot, PostgreSQL").id());
 }
 @Test void tiesGoToTheMainResume(){
  assertEquals(0,ResumeService.best(all,"Office Manager","Run the office.","Excel").id());
 }
 @Test void matchesWholeWordsOnly(){
  assertTrue(ResumeService.has("node.js and c++","c++"));
  assertFalse(ResumeService.has("javascript","java"));
  assertTrue(ResumeService.has("java, spring","java"));
 }
}
