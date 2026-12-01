// SPDX-FileCopyrightText: 2026 Zextras <https://www.zextras.com>
//
// SPDX-License-Identifier: AGPL-3.0-only

package com.zextras.carbonio.message.dispatcher.auth.dal.impl;

import static com.zextras.carbonio.message.dispatcher.auth.PostgresTestSupport.dataSourceFor;
import static com.zextras.carbonio.message.dispatcher.auth.PostgresTestSupport.newContainer;
import static org.junit.jupiter.api.Assertions.*;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class RoomRosterBackfillMigrationIT {

  private static final String SERVER = "carbonio";
  private static final String MIGRATION = "db/migration/V8__mutual_roster_for_room_members.sql";

  private static final String ALICE = "a1111111-0000-0000-0000-000000000001";
  private static final String BOB = "b2222222-0000-0000-0000-000000000002";
  private static final String CAROL = "c3333333-0000-0000-0000-000000000003";
  private static final String DAVE = "d4444444-0000-0000-0000-000000000004";
  private static final String LONE = "e5555555-0000-0000-0000-000000000005";

  @Container static PostgreSQLContainer<?> postgres = newContainer();

  private static DataSource dataSource;

  @BeforeAll
  static void migrate() throws Exception {
    dataSource = dataSourceFor(postgres);
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .target("7")
        .load()
        .migrate();

    try (Connection conn = dataSource.getConnection();
        Statement stmt = conn.createStatement()) {
      stmt.execute(
          "INSERT INTO muc_light_rooms (luser, lserver, version) VALUES ('room1',"
              + " 'muclight.carbonio', 'v')");
      stmt.execute(
          "INSERT INTO muc_light_rooms (luser, lserver, version) VALUES ('room2',"
              + " 'muclight.carbonio', 'v')");
      stmt.execute(
          "INSERT INTO muc_light_rooms (luser, lserver, version) VALUES ('room3',"
              + " 'muclight.carbonio', 'v')");
      // room1: alice, bob, carol; room2: bob, carol, dave (bob and carol share two rooms); room3:
      // lone
      for (String u : new String[] {ALICE, BOB, CAROL}) {
        stmt.execute(
            "INSERT INTO muc_light_occupants (room_id, luser, lserver, aff) SELECT id, '"
                + u
                + "', '"
                + SERVER
                + "', 2 FROM muc_light_rooms WHERE luser = 'room1'");
      }
      for (String u : new String[] {BOB, CAROL, DAVE}) {
        stmt.execute(
            "INSERT INTO muc_light_occupants (room_id, luser, lserver, aff) SELECT id, '"
                + u
                + "', '"
                + SERVER
                + "', 2 FROM muc_light_rooms WHERE luser = 'room2'");
      }
      stmt.execute(
          "INSERT INTO muc_light_occupants (room_id, luser, lserver, aff) SELECT id, '"
              + LONE
              + "', '"
              + SERVER
              + "', 1 FROM muc_light_rooms WHERE luser = 'room3'");

      stmt.execute(
          "INSERT INTO rosterusers (server, username, jid, nick, subscription, ask, askmessage)"
              + " VALUES ('carbonio', '"
              + ALICE
              + "', '"
              + BOB
              + "@carbonio', 'Bobby', 'B', 'N', 'hi')");
      stmt.execute(
          "INSERT INTO rosterusers (server, username, jid, nick, subscription, ask, askmessage)"
              + " VALUES ('carbonio', '"
              + DAVE
              + "', '"
              + BOB
              + "@carbonio', 'Bo', 'T', 'S', 'pls')");
      stmt.execute(
          "INSERT INTO rosterusers (server, username, jid, nick, subscription, ask, askmessage)"
              + " VALUES ('carbonio', '"
              + LONE
              + "', '"
              + ALICE
              + "@carbonio', '', 'N', 'N', '')");
    }

    Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
  }

  private static Map<String, String[]> roster() throws Exception {
    Map<String, String[]> rows = new HashMap<>();
    try (Connection conn = dataSource.getConnection();
        Statement stmt = conn.createStatement();
        ResultSet rs =
            stmt.executeQuery(
                "SELECT username, jid, nick, subscription, ask, askmessage FROM rosterusers")) {
      while (rs.next()) {
        rows.put(
            rs.getString(1) + ">" + rs.getString(2),
            new String[] {rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)});
      }
    }
    return rows;
  }

  private static String key(String from, String to) {
    return from + ">" + to + "@" + SERVER;
  }

  @Test
  void everyPairSharingARoomIsMutualInBothDirections() throws Exception {
    Map<String, String[]> rows = roster();
    String[][] pairs = {{ALICE, BOB}, {ALICE, CAROL}, {BOB, CAROL}, {BOB, DAVE}, {CAROL, DAVE}};
    for (String[] p : pairs) {
      for (String[] dir : new String[][] {{p[0], p[1]}, {p[1], p[0]}}) {
        String[] row = rows.get(key(dir[0], dir[1]));
        assertNotNull(row, "missing " + dir[0] + " -> " + dir[1]);
        assertEquals("B", row[1]);
        assertEquals("N", row[2]);
      }
    }
  }

  @Test
  void usersNotSharingARoomAreNotLinked() throws Exception {
    Map<String, String[]> rows = roster();
    assertNull(rows.get(key(ALICE, DAVE)));
    assertNull(rows.get(key(DAVE, ALICE)));
  }

  @Test
  void existingMutualRowKeepsItsCustomFields() throws Exception {
    String[] row = roster().get(key(ALICE, BOB));
    assertEquals("Bobby", row[0]);
    assertEquals("B", row[1]);
    assertEquals("hi", row[3]);
  }

  @Test
  void pendingSubscriptionIsUpgradedToMutual() throws Exception {
    String[] row = roster().get(key(DAVE, BOB));
    assertEquals("Bo", row[0]);
    assertEquals("B", row[1]);
    assertEquals("N", row[2]);
    assertEquals("pls", row[3]);
  }

  @Test
  void loneUserIsUntouchedAndNoSelfRowsExist() throws Exception {
    Map<String, String[]> rows = roster();
    String[] pre = rows.get(key(LONE, ALICE));
    assertEquals("N", pre[1]);
    assertEquals(1, rows.keySet().stream().filter(k -> k.startsWith(LONE + ">")).count());
    assertTrue(
        rows.keySet().stream()
            .noneMatch(k -> k.startsWith(LONE + ">") && !k.equals(key(LONE, ALICE))));
    assertTrue(rows.keySet().stream().noneMatch(k -> k.endsWith(LONE + "@" + SERVER)));
    try (Connection conn = dataSource.getConnection();
        Statement stmt = conn.createStatement();
        ResultSet rs =
            stmt.executeQuery(
                "SELECT count(*) FROM rosterusers WHERE jid = username || '@' || server")) {
      rs.next();
      assertEquals(0, rs.getInt(1));
    }
  }

  @Test
  void migrationStatementIsIdempotent() throws Exception {
    Map<String, String[]> before = roster();
    String sql;
    try (InputStream in = getClass().getClassLoader().getResourceAsStream(MIGRATION)) {
      assertNotNull(in);
      sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    try (Connection conn = dataSource.getConnection();
        Statement stmt = conn.createStatement()) {
      stmt.execute(sql);
      stmt.execute(sql);
    }
    Map<String, String[]> after = roster();
    assertEquals(before.keySet(), after.keySet());
    before.forEach((k, v) -> assertArrayEquals(v, after.get(k), k));
    assertEquals(11, after.size());
  }
}
