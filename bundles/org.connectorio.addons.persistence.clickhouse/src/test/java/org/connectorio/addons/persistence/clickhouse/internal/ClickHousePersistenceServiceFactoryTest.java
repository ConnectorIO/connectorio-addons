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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.ZoneOffset;
import java.util.Dictionary;
import java.util.Hashtable;
import org.connectorio.addons.test.TestingItemRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openhab.core.i18n.TimeZoneProvider;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.ManagedServiceFactory;

@ExtendWith(MockitoExtension.class)
class ClickHousePersistenceServiceFactoryTest {

  static final String PID = ClickHousePersistenceServiceFactory.SERVICE_ID + ".test";

  @Mock
  BundleContext context;
  @Mock
  ServiceRegistration<?> registration;

  TimeZoneProvider tz = () -> ZoneOffset.UTC;

  @Test
  @SuppressWarnings("unchecked")
  void testFactoryRegistration() {
    doReturn(registration).when(context).registerService(eq(ManagedServiceFactory.class), any(ManagedServiceFactory.class), any(Dictionary.class));
    new ClickHousePersistenceServiceFactoryRegistrar(tz, new TestingItemRegistry(), context);

    ArgumentCaptor<Dictionary<String, Object>> props = ArgumentCaptor.forClass(Dictionary.class);
    verify(context).registerService(eq(ManagedServiceFactory.class), any(ManagedServiceFactory.class), props.capture());
    assertThat(props.getValue().get(Constants.SERVICE_PID)).isEqualTo(ClickHousePersistenceServiceFactory.SERVICE_ID);
    assertThat(props.getValue().get("service.config.factory")).isEqualTo(true);
    assertThat(props.getValue().get("service.config.label")).isEqualTo("ClickHouse Persistence");
    assertThat(props.getValue().get("service.config.description.uri")).isEqualTo(ClickHousePersistenceServiceFactory.DESCRIPTION_URI);
  }

  @Test
  @SuppressWarnings("unchecked")
  void testInstanceRegistration() throws Exception {
    doReturn(registration).when(context).registerService(any(String[].class), any(), any(Dictionary.class));
    ClickHousePersistenceServiceFactory factory = new ClickHousePersistenceServiceFactory(tz, new TestingItemRegistry(), context);

    factory.updated(PID, config(null));
    ArgumentCaptor<Dictionary<String, Object>> props = ArgumentCaptor.forClass(Dictionary.class);
    verify(context).registerService(any(String[].class), any(), props.capture());
    assertThat(props.getValue().get(Constants.SERVICE_PID)).isEqualTo(PID);
    assertThat(props.getValue().get("service.factoryPid")).isEqualTo(ClickHousePersistenceServiceFactory.SERVICE_ID);
    assertThat(props.getValue().get("service.config.label")).isEqualTo("ClickHouse (test)");
    assertThat(props.getValue().get("service.config.description.uri")).isNull();

    factory.updated(PID, config("Archive"));
    verify(context, times(1)).registerService(any(String[].class), any(), any(Dictionary.class));
    verify(registration).setProperties(props.capture());
    assertThat(props.getValue().get("service.config.label")).isEqualTo("Archive");

    factory.deleted(PID);
    verify(registration).unregister();
  }

  private static Dictionary<String, Object> config(String label) {
    Dictionary<String, Object> config = new Hashtable<>();
    config.put("id", "test");
    config.put("url", "jdbc:clickhouse://127.0.0.1:1/default");
    config.put("batchSize", 1);
    if (label != null) {
      config.put("label", label);
    }
    return config;
  }

}
