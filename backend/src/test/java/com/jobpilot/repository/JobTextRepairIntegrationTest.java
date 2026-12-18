package com.jobpilot.repository;

import db.migration.V5__clean_job_text;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.annotation.Transactional;
import javax.sql.DataSource;
import static org.junit.jupiter.api.Assertions.*;

/** Runs the V5 repair against real PostgreSQL rows written the old way (raw entities / escaped markup). */
@SpringBootTest
@Transactional
class JobTextRepairIntegrationTest {
 @Autowired JdbcTemplate jdbc;
 @Autowired DataSource dataSource;

 @Test void cleansLegacyRowsAndLeavesCleanRowsAlone() throws Exception {
  String insert="insert into job_listing(source,external_id,title,company,location,url,description,saved,created_at,updated_at) "
   +"values ('TEST',?,?,?,'Remote','https://example.com/x',?,false,now(),now())";
  jdbc.update(insert,"dirty","QA &amp; Automation Engineer","Velocix R&amp;D",
   "&lt;p&gt;Join the R&amp;amp;D team&lt;/p&gt;&lt;ul&gt;&lt;li&gt;Java&lt;/li&gt;&lt;/ul&gt;");
  jdbc.update(insert,"clean","Plain Engineer","Acme","Nothing to fix here.");

  int changed=V5__clean_job_text.repair(DataSourceUtils.getConnection(dataSource));

  assertEquals(1,changed,"only the dirty row is rewritten");
  var dirty=jdbc.queryForMap("select title,company,description from job_listing where external_id='dirty'");
  assertEquals("QA & Automation Engineer",dirty.get("title"));
  assertEquals("Velocix R&D",dirty.get("company"));
  assertEquals("Join the R&D team\n\n• Java",dirty.get("description"));
  assertEquals("Nothing to fix here.",jdbc.queryForObject("select description from job_listing where external_id='clean'",String.class));
 }
}
