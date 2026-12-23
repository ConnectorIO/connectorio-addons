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

import com.clickhouse.jdbc.Driver;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.items.Item;
import org.openhab.core.items.ItemRegistry;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.persistence.FilterCriteria;
import org.openhab.core.persistence.FilterCriteria.Operator;
import org.openhab.core.persistence.FilterCriteria.Ordering;
import org.openhab.core.persistence.HistoricItem;
import org.openhab.core.persistence.ModifiablePersistenceService;
import org.openhab.core.persistence.PersistenceItemInfo;
import org.openhab.core.persistence.strategy.PersistenceStrategy;
import org.openhab.core.types.State;
import org.openhab.core.types.TypeParser;
import org.openhab.core.types.UnDefType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ClickHousePersistenceService implements ModifiablePersistenceService, AutoCloseable {

  public final static String ID = "clickhouse";

  private static final Pattern TABLE_NAME = Pattern.compile("[A-Za-z0-9_.]+");
  private static final long NANOS = 1_000_000_000L;
  // lower bound of DateTime64, 1900-01-01T00:00:00Z
  private static final long MIN_SECONDS = -2_208_988_800L;

  private final Logger logger = LoggerFactory.getLogger(ClickHousePersistenceService.class);
  private final Driver driver = new Driver();
  private final List<Row> buffer = new ArrayList<>();

  private final String id;
  private final TimeZoneProvider timeZoneProvider;
  private final ItemRegistry itemRegistry;
  private final ScheduledExecutorService scheduler;

  private String label;
  private String url = "jdbc:clickhouse://localhost:8123/default";
  private String table = "openhab";
  private Properties properties = new Properties();
  private int batchSize = 100;
  private int batchInterval = 10;
  private ScheduledFuture<?> flushTask;

  public ClickHousePersistenceService(TimeZoneProvider timeZoneProvider, ItemRegistry itemRegistry) {
    this(ID, timeZoneProvider, itemRegistry);
  }

  public ClickHousePersistenceService(String id, TimeZoneProvider timeZoneProvider, ItemRegistry itemRegistry) {
    this.id = id;
    this.timeZoneProvider = timeZoneProvider;
    this.itemRegistry = itemRegistry;
    this.label = "ClickHouse (" + id + ")";
    this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
      Thread thread = new Thread(runnable, "clickhouse-persistence-" + id);
      thread.setDaemon(true);
      return thread;
    });
  }

  public synchronized void update(Map<String, Object> config) {
    Object customLabel = config.get("label");
    label = customLabel != null && !customLabel.toString().isBlank() ? customLabel.toString() : "ClickHouse (" + id + ")";
    url = config.containsKey("url") ? "" + config.get("url") : url;
    String newTable = config.containsKey("table") ? "" + config.get("table") : table;
    if (!TABLE_NAME.matcher(newTable).matches()) {
      throw new IllegalArgumentException("Invalid table name " + newTable);
    }
    table = newTable;
    batchSize = number(config, "batchSize", batchSize);
    batchInterval = number(config, "batchInterval", batchInterval);

    Properties props = new Properties();
    if (config.get("user") != null) {
      props.setProperty("user", "" + config.get("user"));
    }
    if (config.get("password") != null) {
      props.setProperty("password", "" + config.get("password"));
    }
    properties = props;

    if (flushTask != null) {
      flushTask.cancel(false);
      flushTask = null;
    }
    if (batchSize > 1 && batchInterval > 0) {
      flushTask = scheduler.scheduleWithFixedDelay(this::flush, batchInterval, batchInterval, TimeUnit.SECONDS);
    }

    try (Connection connection = connect(); Statement statement = connection.createStatement()) {
      statement.execute("CREATE TABLE IF NOT EXISTS " + table + " (item LowCardinality(String), "
        + "timestamp DateTime64(9, 'UTC'), value String, numeric Nullable(Float64)) "
        + "ENGINE = MergeTree ORDER BY (item, timestamp)");
    } catch (SQLException e) {
      logger.warn("Could not initialize table {} at {}", table, url, e);
    }
    flush();
  }

  @Override
  public String getId() {
    return id;
  }

  @Override
  public String getLabel(Locale locale) {
    return label;
  }

  @Override
  public void store(Item item) {
    store(item, null);
  }

  @Override
  public void store(Item item, String alias) {
    enqueue(alias != null ? alias : item.getName(), ZonedDateTime.now(timeZoneProvider.getTimeZone()), item.getState());
  }

  @Override
  public void store(Item item, Date date, State state) {
    store(item, ZonedDateTime.ofInstant(date.toInstant(), timeZoneProvider.getTimeZone()), state);
  }

  public void store(Item item, ZonedDateTime time, State state) {
    store(item, time, state, null);
  }

  public void store(Item item, ZonedDateTime time, State state, String alias) {
    enqueue(alias != null ? alias : item.getName(), time, state);
  }

  @Override
  public Iterable<HistoricItem> query(FilterCriteria criteria) {
    return query(criteria, null);
  }

  public Iterable<HistoricItem> query(FilterCriteria criteria, String alias) {
    String itemName = criteria.getItemName();
    if (itemName == null) {
      return Collections.emptyList();
    }

    flush();
    List<Object> params = new ArrayList<>();
    String sql = "SELECT toUnixTimestamp64Nano(timestamp), value FROM " + table
      + where(alias != null ? alias : itemName, criteria, params)
      + " ORDER BY timestamp " + (criteria.getOrdering() == Ordering.DESCENDING ? "DESC" : "ASC")
      + " LIMIT " + criteria.getPageSize() + " OFFSET " + (long) criteria.getPageNumber() * criteria.getPageSize();

    Item item = itemRegistry.get(itemName);
    List<HistoricItem> result = new ArrayList<>();
    try (Connection connection = connect(); PreparedStatement statement = prepare(connection, sql, params);
        ResultSet rs = statement.executeQuery()) {
      while (rs.next()) {
        ZonedDateTime timestamp = timestamp(rs.getLong(1), timeZoneProvider.getTimeZone());
        result.add(new ClickHouseHistoricItem(itemName, timestamp, parse(item, rs.getString(2))));
      }
    } catch (SQLException e) {
      logger.warn("Failed to query item {} from {}", itemName, table, e);
    }
    return result;
  }

  @Override
  public Set<PersistenceItemInfo> getItemInfo() {
    flush();
    Set<PersistenceItemInfo> infos = new TreeSet<>(Comparator.comparing(PersistenceItemInfo::getName));
    String sql = "SELECT item, count(), toUnixTimestamp64Milli(min(timestamp)), toUnixTimestamp64Milli(max(timestamp)) FROM "
      + table + " GROUP BY item";
    try (Connection connection = connect(); Statement statement = connection.createStatement();
        ResultSet rs = statement.executeQuery(sql)) {
      while (rs.next()) {
        infos.add(new ClickHouseItemInfo(rs.getString(1), (int) rs.getLong(2), new Date(rs.getLong(3)), new Date(rs.getLong(4))));
      }
    } catch (SQLException e) {
      logger.warn("Failed to fetch item information from {}", table, e);
    }
    return infos;
  }

  @Override
  public boolean remove(FilterCriteria criteria) throws IllegalArgumentException {
    return remove(criteria, null);
  }

  public boolean remove(FilterCriteria criteria, String alias) throws IllegalArgumentException {
    if (criteria.getItemName() == null) {
      throw new IllegalArgumentException("Item name must be set");
    }

    flush();
    List<Object> params = new ArrayList<>();
    String sql = "DELETE FROM " + table + where(alias != null ? alias : criteria.getItemName(), criteria, params);
    try (Connection connection = connect(); PreparedStatement statement = prepare(connection, sql, params)) {
      statement.executeUpdate();
      return true;
    } catch (SQLException e) {
      logger.warn("Failed to remove entries of item {} from {}", criteria.getItemName(), table, e);
      return false;
    }
  }

  @Override
  public List<PersistenceStrategy> getDefaultStrategies() {
    return Collections.emptyList();
  }

  public synchronized void flush() {
    List<Row> rows;
    synchronized (buffer) {
      if (buffer.isEmpty()) {
        return;
      }
      rows = new ArrayList<>(buffer);
      buffer.clear();
    }

    String sql = "INSERT INTO " + table + " (item, timestamp, value, numeric) VALUES (?, fromUnixTimestamp64Nano(toInt64(?), 'UTC'), ?, ?)";
    try (Connection connection = connect(); PreparedStatement statement = connection.prepareStatement(sql)) {
      for (Row row : rows) {
        statement.setString(1, row.name);
        statement.setLong(2, row.timestamp);
        statement.setString(3, row.value);
        if (row.numeric == null) {
          statement.setNull(4, Types.DOUBLE);
        } else {
          statement.setDouble(4, row.numeric);
        }
        statement.addBatch();
      }
      statement.executeBatch();
      logger.trace("Written {} entries to {}", rows.size(), table);
    } catch (SQLException | RuntimeException e) {
      logger.warn("Failed to write {} entries to {}, dropping them", rows.size(), table, e);
    }
  }

  @Override
  public void close() {
    synchronized (this) {
      if (flushTask != null) {
        flushTask.cancel(false);
        flushTask = null;
      }
    }
    flush();
    scheduler.shutdown();
  }

  private void enqueue(String name, ZonedDateTime time, State state) {
    if (state instanceof UnDefType) {
      return;
    }

    boolean full;
    synchronized (buffer) {
      buffer.add(new Row(name, nanos(time), state.toFullString(), numeric(state)));
      full = buffer.size() >= batchSize;
    }
    if (full) {
      flush();
    }
  }

  private Connection connect() throws SQLException {
    Connection connection = driver.connect(url, properties);
    if (connection == null) {
      throw new SQLException("Unsupported connection url " + url);
    }
    return connection;
  }

  private static PreparedStatement prepare(Connection connection, String sql, List<Object> params) throws SQLException {
    PreparedStatement statement = connection.prepareStatement(sql);
    for (int index = 0; index < params.size(); index++) {
      statement.setObject(index + 1, params.get(index));
    }
    return statement;
  }

  private static String where(String name, FilterCriteria criteria, List<Object> params) {
    StringBuilder sql = new StringBuilder(" WHERE item = ?");
    params.add(name);
    if (criteria.getBeginDate() != null) {
      sql.append(" AND timestamp >= fromUnixTimestamp64Nano(toInt64(?), 'UTC')");
      params.add(nanos(criteria.getBeginDate()));
    }
    if (criteria.getEndDate() != null) {
      sql.append(" AND timestamp <= fromUnixTimestamp64Nano(toInt64(?), 'UTC')");
      params.add(nanos(criteria.getEndDate()));
    }

    State state = criteria.getState();
    if (state != null && criteria.getOperator() != null) {
      Double numeric = numeric(state);
      if (numeric != null) {
        sql.append(" AND numeric ").append(operator(criteria.getOperator())).append(" ?");
        params.add(numeric);
      } else if (criteria.getOperator() == Operator.EQ || criteria.getOperator() == Operator.NEQ) {
        sql.append(" AND value ").append(operator(criteria.getOperator())).append(" ?");
        params.add(state.toFullString());
      }
    }
    return sql.toString();
  }

  private static String operator(Operator operator) {
    switch (operator) {
      case NEQ: return "!=";
      case GT: return ">";
      case LT: return "<";
      case GTE: return ">=";
      case LTE: return "<=";
      default: return "=";
    }
  }

  private static Double numeric(State state) {
    DecimalType decimal = state.as(DecimalType.class);
    return decimal == null ? null : decimal.doubleValue();
  }

  static long nanos(ZonedDateTime time) {
    Instant instant = time.toInstant();
    if (instant.getEpochSecond() < MIN_SECONDS) {
      return MIN_SECONDS * NANOS;
    }
    try {
      return Math.addExact(Math.multiplyExact(instant.getEpochSecond(), NANOS), instant.getNano());
    } catch (ArithmeticException e) {
      return Long.MAX_VALUE;
    }
  }

  static ZonedDateTime timestamp(long nanos, ZoneId zone) {
    return Instant.ofEpochSecond(Math.floorDiv(nanos, NANOS), Math.floorMod(nanos, NANOS)).atZone(zone);
  }

  private static State parse(Item item, String value) {
    State state = item == null ? null : TypeParser.parseState(item.getAcceptedDataTypes(), value);
    return state != null ? state : new StringType(value);
  }

  private static int number(Map<String, Object> config, String key, int defaultValue) {
    if (!config.containsKey(key)) {
      return defaultValue;
    }
    try {
      return Integer.parseInt(("" + config.get(key)).replaceAll("\\.0+$", ""));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("Invalid value for " + key);
    }
  }

  static class Row {
    final String name;
    final long timestamp;
    final String value;
    final Double numeric;

    Row(String name, long timestamp, String value, Double numeric) {
      this.name = name;
      this.timestamp = timestamp;
      this.value = value;
      this.numeric = numeric;
    }
  }

}
