/*
 * Copyright (C) 2023-2023 ConnectorIO Sp. z o.o.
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
package org.connectorio.addons.binding.wmbus.internal.handler;

import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.connectorio.addons.binding.handler.GenericThingHandlerBase;
import org.connectorio.addons.binding.wmbus.WMBusBindingConstants;
import org.connectorio.addons.binding.wmbus.dispatch.WMBusMessageListener;
import org.connectorio.addons.binding.wmbus.internal.config.BridgeConfig;
import org.connectorio.addons.binding.wmbus.internal.config.ChannelConfig;
import org.connectorio.addons.binding.wmbus.internal.config.DeviceConfig;
import org.connectorio.addons.io.transport.mbus.data.Addresses;
import org.connectorio.addons.io.transport.mbus.data.RecordStates;
import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.MBusResult;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.openhab.core.i18n.TimeZoneProvider;
import org.openhab.core.library.types.QuantityType;
import org.openhab.core.library.unit.Units;
import org.openhab.core.thing.Channel;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.binding.ThingHandlerCallback;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.openhab.core.types.Command;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WMBusDeviceThingHandler<B extends WMBusBridgeHandler<BridgeConfig>>
  extends GenericThingHandlerBase<B, DeviceConfig> implements WMBusMessageListener {

  private final Logger logger = LoggerFactory.getLogger(WMBusDeviceThingHandler.class);
  private final Map<ChannelKey, List<ChannelUID>> channelMap = new ConcurrentHashMap<>();
  private final TimeZoneProvider timeZoneProvider;

  private String encryptionKey;
  private boolean discoverChannels;
  private MBusAddress address;

  public WMBusDeviceThingHandler(Thing thing, TimeZoneProvider timeZoneProvider) {
    super(thing);
    this.timeZoneProvider = timeZoneProvider;
  }

  @Override
  public void initialize() {
    DeviceConfig config = getConfigAs(DeviceConfig.class);
    discoverChannels = config.discoverChannels;
    encryptionKey = config.encryptionKey == null || config.encryptionKey.isBlank() ? null : config.encryptionKey.trim();

    if (Boolean.parseBoolean(getThing().getProperties().get(WMBusBindingConstants.THING_PROPERTY_ENCRYPTED)) && encryptionKey == null) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_PENDING, "Provide encryption key.");
      return;
    }
    if (config.manufacturerId == null || config.deviceType == null) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, "Manufacturer and device type must be set.");
      return;
    }

    Optional<B> bridgeHandler = getBridgeHandler();
    if (bridgeHandler.isEmpty()) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_UNINITIALIZED, "Could not find bridge");
      return;
    }

    try {
      address = Addresses.address(config.serialNumber, config.manufacturerId.trim().toUpperCase(), config.version, config.deviceType);
      if (encryptionKey != null) {
        bridgeHandler.get().getKeyStore().add(Addresses.identification(config.serialNumber), encryptionKey);
      }
    } catch (IllegalArgumentException e) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, e.getMessage());
      return;
    }

    channelMap.clear();
    for (Channel channel : getThing().getChannels()) {
      if (WMBusBindingConstants.CHANNEL_TYPE_RSSI.equals(channel.getChannelTypeUID())) {
        continue;
      }
      ChannelConfig channelConfig = channel.getConfiguration().as(ChannelConfig.class);
      if (channelConfig.dib == null || channelConfig.vib == null) {
        continue;
      }
      ChannelKey channelKey = new ChannelKey(channelConfig.dib, channelConfig.vib);
      channelMap.computeIfAbsent(channelKey, key -> new ArrayList<>()).add(channel.getUID());
    }

    bridgeHandler.get().getDispatcher().thenAccept(dispatcher -> dispatcher.attach(this));
    updateStatus(ThingStatus.ONLINE);
  }

  @Override
  public void dispose() {
    if (address != null) {
      getBridgeHandler().ifPresent(bridge -> bridge.getDispatcher().thenAccept(dispatcher -> dispatcher.detach(this)));
    }
    super.dispose();
  }

  @Override
  public void handleCommand(ChannelUID channelUID, Command command) {
  }

  @Override
  public MBusAddress getAddress() {
    return address;
  }

  @Override
  public void onMessage(MBusTelegram telegram) {
    ThingHandlerCallback callback = getCallback();
    if (callback == null) {
      return;
    }

    if (discoverChannels) {
      discoverChannels(telegram);
    }

    double signalStrength = getBridgeHandler().map(bridge -> bridge.getSignalStrength(telegram)).orElse(Double.NaN);
    if (!Double.isNaN(signalStrength)) {
      callback.stateUpdated(new ChannelUID(getThing().getUID(), "rssi"), new QuantityType<>(signalStrength, Units.DECIBEL_MILLIWATTS));
    }

    // make sure we update status only when we receive message/frame
    updateStatus(ThingStatus.ONLINE);
    for (int index = 0; index < telegram.getRecords().size(); index++) {
      MBusRecord record = telegram.getRecords().get(index);
      List<ChannelUID> channels = channelMap.get(ChannelKey.of(record));
      if (channels != null) {
        for (ChannelUID channel : channels) {
          callback.stateUpdated(channel, RecordStates.toState(record, timeZoneProvider.getTimeZone()));
        }
      }
    }
  }

  @Override
  public void onRejected(MBusResult result, MBusAddress sender) {
    if (result == MBusResult.KEY_MISSING) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_PENDING, "Device uses encrypted communication. Encryption key is missing, please update configuration.");
    } else if (result == MBusResult.WRONG_KEY) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, "Wrong encryption key - could not decrypt payload.");
    } else {
      logger.debug("Could not decode message of {}: {}", sender, result);
    }
  }

  private void discoverChannels(MBusTelegram telegram) {
    Map<ChannelUID, Channel> newChannels = new LinkedHashMap<>();
    for (int index = 0; index < telegram.getRecords().size(); index++) {
      MBusRecord record = telegram.getRecords().get(index);
      if (!channelMap.containsKey(ChannelKey.of(record))) {
        Channel channel = DataRecordChannelMapper.createChannel(getThing().getUID(), record);
        if (getThing().getChannel(channel.getUID()) == null) {
          newChannels.put(channel.getUID(), channel);
        }
      }
    }

    if (!newChannels.isEmpty()) {
      // thing update re-initializes handler, it must not be done by receiver thread
      scheduler.execute(() -> {
        ThingBuilder thingBuilder = editThing();
        newChannels.values().stream()
          .filter(channel -> getThing().getChannel(channel.getUID()) == null)
          .forEach(thingBuilder::withChannel);
        updateThing(thingBuilder.build());
      });
    }
  }

}
