package com.jobpilot.repository;
import java.time.Instant;
/** Lightweight list row: everything a job card needs, without the full description. */
public record JobSummary(Long id,String source,String title,String company,String location,String url,
  String snippet,boolean saved,Instant createdAt){}
