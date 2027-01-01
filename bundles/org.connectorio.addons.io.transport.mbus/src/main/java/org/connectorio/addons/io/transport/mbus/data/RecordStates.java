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
package org.connectorio.addons.io.transport.mbus.data;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import javax.measure.Unit;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.openhab.core.library.types.DateTimeType;
import org.openhab.core.library.types.DecimalType;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.types.StringType;
import org.openhab.core.types.State;
import org.openhab.core.types.UnDefType;
import org.openhab.core.types.util.UnitUtils;

/**
 * Converts values of M-Bus records into openHAB states. Records are reused by PDK, so conversion must happen within
 * handler call.
 */
public final class RecordStates {

  private static final Map<String, Optional<Unit<?>>> UNITS = new ConcurrentHashMap<>();

  private RecordStates() {
  }

  public static State toState(MBusRecord record, ZoneId zone) {
    if (record.isFaulty()) {
      return UnDefType.UNDEF;
    }
    try {
      switch (record.getType()) {
        case NUMBER:
        case FLOAT:
          return number(record.toBigDecimal(), record.getUnit());
        case DATE:
          return new DateTimeType(record.toLocalDate().atStartOfDay(zone));
        case DATE_TIME:
          return new DateTimeType(record.toLocalDateTime().atZone(zone));
        case TIME:
          return new StringType(record.toLocalTime().toString());
        case TEXT:
          return new StringType(record.getText());
        case BYTES:
          return new StringType(record.getData().toHexString());
        default:
          return UnDefType.UNDEF;
      }
    } catch (DateTimeException | IllegalStateException e) {
      return UnDefType.UNDEF;
    }
  }

  public static State number(BigDecimal value, String symbol) {
    Unit<?> unit = unit(symbol);
    return unit == null ? new DecimalType(value) : new QuantityType<>(value, unit);
  }

  public static Unit<?> unit(String symbol) {
    if (symbol == null || symbol.isBlank()) {
      return null;
    }
    return UNITS.computeIfAbsent(symbol, RecordStates::parse).orElse(null);
  }

  private static Optional<Unit<?>> parse(String symbol) {
    try {
      return Optional.ofNullable(UnitUtils.parseUnit(symbol));
    } catch (RuntimeException e) {
      return Optional.empty();
    }
  }

}
