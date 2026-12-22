/*
 * Copyright (C) 2026-2026 ConnectorIO Sp. z o.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.connectorio.addons.persistence.clickhouse.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.clickhouse.jdbc.Driver;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import javax.measure.quantity.Temperature;
import org.connectorio.addons.test.StubItemBuilder;
import org.connectorio.addons.test.StubUnitProvider;
import org.connectorio.addons.test.TestingItemRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.items.Item;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.OnOffType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.library.unit.SIUnits;
import org.openhab.core.persistence.FilterCriteria;
import org.openhab.core.persistence.FilterCriteria.Operator;
import org.openhab.core.persistence.FilterCriteria.Ordering;
import org.openhab.core.persistence.HistoricItem;
import org.openhab.core.persistence.PersistenceItemInfo;
import org.openhab.core.types.State;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers(disabledWithoutDocker = true)
class ClickHousePersistenceServiceTest {

  static final String PASSWORD = "test";
  static final ZonedDateTime BASE = ZonedDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC);

  @Container
  static GenericContainer<?> clickhouse = new GenericContainer<>(DockerImageName.parse("clickhouse/clickhouse-server:24.8"))
    .withEnv("CLICKHOUSE_PASSWORD", PASSWORD)
    .withExposedPorts(8123)
    .waitingFor(Wait.forHttp("/ping").forStatusCode(200));

  static int tables = 0;

  TimeZoneProvider tz = () -> ZoneOffset.UTC;
  Item number = StubItemBuilder.createNumber("number").build();
  Item temperature = StubItemBuilder.createQuantity(new StubUnitProvider().withDimension(Temperature.class, SIUnits.CELSIUS), Temperature.class, "temperature").build();
  Item toggle = StubItemBuilder.createSwitch("toggle").build();
  Item text = StubItemBuilder.createString("text").build();

  String table = "test_" + (++tables);
  ClickHousePersistenceService service;

  @AfterEach
  void tearDown() {
    if (service != null) {
      service.close();
    }
  }

  @Test
  void testStoreAndQuery() {
    service = create(1, 0);
    for (int index = 0; index < 5; index++) {
      service.store(number, BASE.plusMinutes(index), new DecimalType(index));
    }

    assertThat(states(new FilterCriteria().setItemName("number")))
      .containsExactly(new DecimalType(4), new DecimalType(3), new DecimalType(2), new DecimalType(1), new DecimalType(0));
    assertThat(states(new FilterCriteria().setItemName("number").setOrdering(Ordering.ASCENDING)))
      .containsExactly(new DecimalType(0), new DecimalType(1), new DecimalType(2), new DecimalType(3), new DecimalType(4));
    assertThat(states(new FilterCriteria().setItemName("number").setOrdering(Ordering.DESCENDING).setPageSize(2).setPageNumber(1)))
      .containsExactly(new DecimalType(2), new DecimalType(1));
    assertThat(states(new FilterCriteria().setItemName("number").setOrdering(Ordering.ASCENDING)
        .setBeginDate(BASE.plusMinutes(1)).setEndDate(BASE.plusMinutes(3))))
      .containsExactly(new DecimalType(1), new DecimalType(2), new DecimalType(3));
    assertThat(states(new FilterCriteria().setItemName("number").setOrdering(Ordering.ASCENDING)
        .setOperator(Operator.GT).setState(new DecimalType(2))))
      .containsExactly(new DecimalType(3), new DecimalType(4));

    List<HistoricItem> items = query(new FilterCriteria().setItemName("number").setPageSize(1));
    assertThat(items).hasSize(1);
    assertThat(items.get(0).getName()).isEqualTo("number");
    assertThat(items.get(0).getTimestamp().toInstant()).isEqualTo(BASE.plusMinutes(4).toInstant());
  }

  @Test
  void testNanosecondPrecision() {
    service = create(1, 0);
    service.store(number, BASE.plusNanos(123_456_789), new DecimalType(3));
    service.store(number, BASE.plusNanos(2), new DecimalType(2));
    service.store(number, BASE.plusNanos(1), new DecimalType(1));

    List<HistoricItem> items = query(new FilterCriteria().setItemName("number").setOrdering(Ordering.ASCENDING));
    assertThat(items).extracting(item -> item.getTimestamp().toInstant())
      .containsExactly(BASE.plusNanos(1).toInstant(), BASE.plusNanos(2).toInstant(), BASE.plusNanos(123_456_789).toInstant());
    assertThat(items).extracting(HistoricItem::getState)
      .containsExactly(new DecimalType(1), new DecimalType(2), new DecimalType(3));

    assertThat(states(new FilterCriteria().setItemName("number").setOrdering(Ordering.ASCENDING)
        .setBeginDate(BASE.plusNanos(2)).setEndDate(BASE.plusNanos(123_456_789))))
      .containsExactly(new DecimalType(2), new DecimalType(3));
  }

  @Test
  void testNanosConversion() {
    ZonedDateTime time = BASE.plusNanos(123_456_789);
    assertThat(ClickHousePersistenceService.timestamp(ClickHousePersistenceService.nanos(time), ZoneOffset.UTC)).isEqualTo(time);
    ZonedDateTime old = ZonedDateTime.of(1950, 6, 1, 0, 0, 0, 7, ZoneOffset.UTC);
    assertThat(ClickHousePersistenceService.timestamp(ClickHousePersistenceService.nanos(old), ZoneOffset.UTC)).isEqualTo(old);
    assertThat(ClickHousePersistenceService.nanos(ZonedDateTime.of(1800, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC))).isEqualTo(-2_208_988_800L * 1_000_000_000L);
    assertThat(ClickHousePersistenceService.nanos(ZonedDateTime.of(3000, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC))).isEqualTo(Long.MAX_VALUE);
  }

  @Test
  void testStateTypes() {
    service = create(1, 0);
    service.store(temperature, BASE, new QuantityType<>("21.5 °C"));
    service.store(toggle, BASE, OnOffType.ON);
    service.store(text, BASE, new StringType("hello world"));

    assertThat(states(new FilterCriteria().setItemName("temperature"))).containsExactly(new QuantityType<>("21.5 °C"));
    assertThat(states(new FilterCriteria().setItemName("toggle"))).containsExactly(OnOffType.ON);
    assertThat(states(new FilterCriteria().setItemName("text"))).containsExactly(new StringType("hello world"));
  }

  @Test
  void testAlias() {
    service = create(1, 0);
    service.store(number, BASE, new DecimalType(10), "alias");

    assertThat(states(new FilterCriteria().setItemName("number"))).isEmpty();
    List<HistoricItem> items = StreamSupport.stream(service.query(new FilterCriteria().setItemName("number"), "alias").spliterator(), false)
      .collect(Collectors.toList());
    assertThat(items).hasSize(1);
    assertThat(items.get(0).getName()).isEqualTo("number");
    assertThat(items.get(0).getState()).isEqualTo(new DecimalType(10));
  }

  @Test
  void testItemInfoAndRemove() {
    service = create(1, 0);
    for (int index = 0; index < 3; index++) {
      service.store(number, BASE.plusMinutes(index), new DecimalType(index));
    }
    service.store(toggle, BASE, OnOffType.OFF);

    assertThat(service.getItemInfo()).extracting(PersistenceItemInfo::getName, PersistenceItemInfo::getCount)
      .containsExactly(tuple("number", 3), tuple("toggle", 1));

    assertThat(service.remove(new FilterCriteria().setItemName("number").setEndDate(BASE.plusMinutes(1)))).isTrue();
    assertThat(states(new FilterCriteria().setItemName("number"))).containsExactly(new DecimalType(2));
    assertThat(states(new FilterCriteria().setItemName("toggle"))).containsExactly(OnOffType.OFF);
  }

  @Test
  void testBatchSize() throws Exception {
    service = create(3, 0);
    service.store(number, BASE, new DecimalType(1));
    service.store(number, BASE.plusMinutes(1), new DecimalType(2));
    assertThat(count()).isZero();

    service.store(number, BASE.plusMinutes(2), new DecimalType(3));
    assertThat(count()).isEqualTo(3);
  }

  @Test
  void testBatchInterval() throws Exception {
    service = create(100, 1);
    service.store(number, BASE, new DecimalType(1));
    assertThat(count()).isZero();

    long deadline = System.currentTimeMillis() + 5000;
    while (count() == 0 && System.currentTimeMillis() < deadline) {
      Thread.sleep(100);
    }
    assertThat(count()).isEqualTo(1);
  }

  @Test
  void testCloseAndQueryFlush() throws Exception {
    service = create(100, 0);
    service.store(number, BASE, new DecimalType(1));
    assertThat(count()).isZero();
    assertThat(states(new FilterCriteria().setItemName("number"))).containsExactly(new DecimalType(1));

    service.store(number, BASE.plusMinutes(1), new DecimalType(2));
    assertThat(count()).isEqualTo(1);
    service.close();
    assertThat(count()).isEqualTo(2);
  }

  private ClickHousePersistenceService create(int batchSize, int batchInterval) {
    ClickHousePersistenceService service = new ClickHousePersistenceService(tz, new TestingItemRegistry(number, temperature, toggle, text));
    Map<String, Object> config = new HashMap<>();
    config.put("url", url());
    config.put("user", "default");
    config.put("password", PASSWORD);
    config.put("table", table);
    config.put("batchSize", batchSize);
    config.put("batchInterval", batchInterval);
    service.update(config);
    return service;
  }

  private List<HistoricItem> query(FilterCriteria criteria) {
    return StreamSupport.stream(service.query(criteria).spliterator(), false).collect(Collectors.toList());
  }

  private List<State> states(FilterCriteria criteria) {
    return query(criteria).stream().map(HistoricItem::getState).collect(Collectors.toList());
  }

  private long count() throws SQLException {
    Properties properties = new Properties();
    properties.setProperty("user", "default");
    properties.setProperty("password", PASSWORD);
    try (Connection connection = new Driver().connect(url(), properties); Statement statement = connection.createStatement();
        ResultSet rs = statement.executeQuery("SELECT count() FROM " + table)) {
      rs.next();
      return rs.getLong(1);
    }
  }

  private static String url() {
    return "jdbc:clickhouse://" + clickhouse.getHost() + ":" + clickhouse.getMappedPort(8123) + "/default";
  }

}
