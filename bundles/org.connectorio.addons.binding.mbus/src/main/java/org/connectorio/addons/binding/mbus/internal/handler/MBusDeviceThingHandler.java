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
package org.connectorio.addons.binding.mbus.internal.handler;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.connectorio.addons.binding.handler.polling.common.BasePollingThingHandler;
import org.connectorio.addons.binding.mbus.config.BridgeConfig;
import org.connectorio.addons.binding.mbus.config.ChannelConfig;
import org.connectorio.addons.binding.mbus.config.DeviceConfig;
import org.connectorio.addons.binding.mbus.internal.handler.converter.Converter;
import org.connectorio.addons.binding.mbus.internal.handler.source.ChannelKey;
import org.connectorio.addons.binding.mbus.internal.handler.source.MBusChannelCallback;
import org.connectorio.addons.binding.mbus.internal.handler.source.MBusPrimaryAddressSampler;
import org.connectorio.addons.binding.mbus.internal.handler.source.MBusRecordCallback;
import org.connectorio.addons.binding.mbus.internal.handler.source.MBusSampler;
import org.connectorio.addons.binding.mbus.internal.handler.source.MBusSecondaryAddressSampler;
import org.connectorio.addons.binding.source.SourceFactory;
import org.connectorio.addons.binding.source.sampling.SamplingSource;
import org.connectorio.pdk.mbus.MBusAddress;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.connectorio.pdk.mbus.decoder.MBusTelegram;
import org.connectorio.pdk.mbus.wired.MBusMaster;
import org.openhab.core.thing.Channel;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.Thing;
import org.openhab.core.thing.ThingStatus;
import org.openhab.core.thing.ThingStatusDetail;
import org.openhab.core.thing.binding.builder.ThingBuilder;
import org.openhab.core.types.Command;
import org.openhab.core.types.RefreshType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MBusDeviceThingHandler extends BasePollingThingHandler<MBusBridgeHandler<BridgeConfig>, DeviceConfig> {
  private final Logger logger = LoggerFactory.getLogger(MBusDeviceThingHandler.class);

  private final Map<ChannelUID, ChannelKey> channelMapping = new ConcurrentHashMap<>();
  private final Converter converter;
  private final SourceFactory sourceFactory;
  private MBusMaster master;
  private SamplingSource<MBusSampler> source;
  private Integer address;
  private MBusAddress secondaryAddress;
  private boolean discoverChannels;

  public MBusDeviceThingHandler(Thing thing, Converter converter, SourceFactory sourceFactory) {
    super(thing);
    this.converter = converter;
    this.sourceFactory = sourceFactory;
  }

  @Override
  public void initialize() {
    CompletableFuture<MBusMaster> bridgeConnection = getBridgeHandler()
      .map(MBusBridgeHandler::getConnection)
      .orElse(null);

    if (bridgeConnection == null) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_UNINITIALIZED, "Could not find bridge");
      return;
    }

    DeviceConfig config = getConfigAs(DeviceConfig.class);
    MBusAddress configuredSecondaryAddress;
    try {
      configuredSecondaryAddress = config.getSecondaryAddress();
    } catch (IllegalArgumentException e) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, "Invalid secondary address: " + e.getMessage());
      return;
    }
    if (config.address == null && configuredSecondaryAddress == null) {
      updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, "Missing device address and/or secondary address components");
      return;
    }

    channelMapping.clear();
    Map<ChannelKey, Consumer<MBusRecord>> callbacks = new HashMap<>();
    for (Channel channel : getThing().getChannels()) {
      ChannelConfig channelConfig = channel.getConfiguration().as(ChannelConfig.class);
      if (channelConfig.dib == null || channelConfig.vib == null) {
        continue;
      }
      ChannelKey channelKey = new ChannelKey(channelConfig.dib, channelConfig.vib);
      if (channelMapping.containsValue(channelKey)) {
        updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.CONFIGURATION_ERROR, "Detected duplicate mapping " + channelKey + ", channel key must be unique.");
        return;
      }
      callbacks.put(channelKey, new MBusRecordCallback(converter, new MBusChannelCallback(getCallback(), channel)));
      channelMapping.put(channel.getUID(), channelKey);
    }

    bridgeConnection.whenComplete((result, error) -> {
      if (error != null) {
        updateStatus(ThingStatus.OFFLINE, ThingStatusDetail.BRIDGE_OFFLINE, "Bridge supplied connection is not available");
        return;
      }
      this.master = result;
      this.address = config.address;
      this.secondaryAddress = configuredSecondaryAddress;
      this.discoverChannels = config.discoverChannels;

      this.source = sourceFactory.sampling(scheduler);
      Consumer<MBusTelegram> observer = discoverChannels ? this::discoverChannels : null;
      source.add(config.refreshInterval, thing.getUID().getAsString(), sampler(callbacks, observer));
      source.start();

      updateStatus(ThingStatus.ONLINE);
    });
  }

  @Override
  public void dispose() {
    if (source != null) {
      source.stop();
      source = null;
    }
    super.dispose();
  }

  private MBusSampler sampler(Map<ChannelKey, Consumer<MBusRecord>> callbacks, Consumer<MBusTelegram> observer) {
    if (secondaryAddress != null) {
      return new MBusSecondaryAddressSampler(master, secondaryAddress, callbacks, observer);
    }
    return new MBusPrimaryAddressSampler(master, address, callbacks, observer);
  }

  private void discoverChannels(MBusTelegram telegram) {
    Map<ChannelUID, Channel> newChannels = new LinkedHashMap<>();
    for (int index = 0; index < telegram.getRecords().size(); index++) {
      MBusRecord record = telegram.getRecords().get(index);
      ChannelKey channelKey = ChannelKey.of(record);
      if (!channelMapping.containsValue(channelKey)) {
        Channel channel = RecordChannelMapper.createChannel(getThing().getUID(), record);
        if (getThing().getChannel(channel.getUID()) == null) {
          newChannels.put(channel.getUID(), channel);
        }
      }
    }

    if (!newChannels.isEmpty()) {
      // thing update re-initializes handler, it can not be done by thread which performs readout
      scheduler.execute(() -> {
        logger.debug("Adding {} channels discovered in readout of {}", newChannels.size(), getThing().getUID());
        ThingBuilder thingBuilder = editThing();
        newChannels.values().stream()
          .filter(channel -> getThing().getChannel(channel.getUID()) == null)
          .forEach(thingBuilder::withChannel);
        updateThing(thingBuilder.build());
      });
    }
  }

  @Override
  public void handleCommand(ChannelUID channelUID, Command command) {
    if (channelMapping.containsKey(channelUID)) {
      if (RefreshType.REFRESH.equals(command) && this.source != null) {
        ChannelKey channelKey = channelMapping.get(channelUID);
        // read channel status independently of scheduled tasks
        Channel channel = thing.getChannel(channelUID);
        source.request(sampler(Map.of(
          channelKey, new MBusRecordCallback(converter, new MBusChannelCallback(getCallback(), channel))
        ), null));
        return;
      }
    }
    logger.warn("Unsupported command {} for channel {}, M-Bus binding is read only integration", command, channelUID);
  }

  @Override
  protected Long getDefaultPollingInterval() {
    return null;
  }

}
