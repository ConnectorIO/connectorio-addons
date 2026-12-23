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

import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.items.ItemRegistry;
import org.openhab.core.persistence.ModifiablePersistenceService;
import org.openhab.core.persistence.PersistenceService;
import org.openhab.core.persistence.QueryablePersistenceService;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.ConfigurationException;
import org.osgi.service.cm.ManagedServiceFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Managed Service factory which creates a new instance of persistence service for each configuration
 * matching 'org.connectorio.addons.persistence.clickhouse-*'.
 */
public class ClickHousePersistenceServiceFactory implements ManagedServiceFactory {

  public final static String SERVICE_ID = "org.connectorio.addons.persistence.clickhouse";
  public final static String DESCRIPTION_URI = "connectorio:clickhouse-persistence-service";

  private final Logger logger = LoggerFactory.getLogger(ClickHousePersistenceServiceFactory.class);
  private final Map<String, Entry<ServiceRegistration<?>, ClickHousePersistenceService>> registrations = new ConcurrentHashMap<>();
  private final Map<String, String> idMapping = new ConcurrentHashMap<>();
  private final TimeZoneProvider timeZoneProvider;
  private final ItemRegistry itemRegistry;
  private final BundleContext context;

  public ClickHousePersistenceServiceFactory(TimeZoneProvider timeZoneProvider, ItemRegistry itemRegistry, BundleContext context) {
    this.timeZoneProvider = timeZoneProvider;
    this.itemRegistry = itemRegistry;
    this.context = context;
  }

  @Override
  public String getName() {
    return "ClickHouse Persistence Service Factory";
  }

  @Override
  public void updated(String pid, Dictionary<String, ?> properties) throws ConfigurationException {
    String id = ("" + properties.get("id")).trim();
    if (id.isEmpty() || "null".equals(id)) {
      throw new ConfigurationException("id", "Invalid value - must be string");
    }

    if (registrations.containsKey(pid) && !pid.equals(idMapping.get(id))) {
      deleted(pid);
    }

    Map<String, Object> config = new HashMap<>();
    Enumeration<String> keys = properties.keys();
    while (keys.hasMoreElements()) {
      String key = keys.nextElement();
      config.put(key, properties.get(key));
    }

    Entry<ServiceRegistration<?>, ClickHousePersistenceService> registration = registrations.get(pid);
    ClickHousePersistenceService service = registration != null ? registration.getValue()
      : new ClickHousePersistenceService(id, timeZoneProvider, itemRegistry);
    try {
      service.update(config);
    } catch (IllegalArgumentException e) {
      logger.warn("Invalid configuration of ClickHouse persistence service {}", id, e);
    }

    if (registration != null) {
      registration.getKey().setProperties(properties(pid, service));
      return;
    }

    registrations.put(pid, new SimpleEntry<>(context.registerService(new String[] {
      PersistenceService.class.getName(),
      QueryablePersistenceService.class.getName(),
      ModifiablePersistenceService.class.getName()
    }, service, properties(pid, service)), service));
    idMapping.put(id, pid);
  }

  static Dictionary<String, Object> factoryProperties() {
    Dictionary<String, Object> props = new Hashtable<>();
    props.put(Constants.SERVICE_PID, SERVICE_ID);
    props.put("service.config.factory", true);
    props.put("service.config.label", "ClickHouse Persistence");
    props.put("service.config.category", "ConnectorIO Gateway");
    props.put("service.config.description.uri", DESCRIPTION_URI);
    return props;
  }

  private static Dictionary<String, Object> properties(String pid, ClickHousePersistenceService service) {
    Dictionary<String, Object> props = new Hashtable<>();
    props.put(Constants.SERVICE_PID, pid);
    props.put("service.factoryPid", SERVICE_ID);
    props.put("service.config.label", service.getLabel(null));
    return props;
  }

  @Override
  public void deleted(String pid) {
    Entry<ServiceRegistration<?>, ClickHousePersistenceService> registration = registrations.remove(pid);
    idMapping.values().remove(pid);
    if (registration != null) {
      registration.getKey().unregister();
      registration.getValue().close();
    }
  }

  public void close() {
    for (String pid : new ArrayList<>(registrations.keySet())) {
      deleted(pid);
    }
  }

}
