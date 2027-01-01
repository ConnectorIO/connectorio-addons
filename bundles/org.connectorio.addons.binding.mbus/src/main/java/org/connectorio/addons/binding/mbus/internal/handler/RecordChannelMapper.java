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
package org.connectorio.addons.binding.mbus.internal.handler;

import java.util.Map;
import org.connectorio.addons.binding.mbus.MBusBindingConstants;
import org.connectorio.addons.binding.mbus.internal.handler.source.ChannelKey;
import org.connectorio.addons.io.transport.mbus.data.RecordLabels;
import org.connectorio.pdk.mbus.decoder.MBusRecord;
import org.openhab.core.config.core.Configuration;
import org.openhab.core.library.CoreItemFactory;
import org.openhab.core.thing.Channel;
import org.openhab.core.thing.ChannelUID;
import org.openhab.core.thing.ThingUID;
import org.openhab.core.thing.binding.builder.ChannelBuilder;
import org.openhab.core.thing.type.ChannelKind;
import org.openhab.core.thing.type.ChannelTypeUID;

public class RecordChannelMapper {

  public static Channel createChannel(ThingUID thingUID, MBusRecord record) {
    ChannelKey channelKey = ChannelKey.of(record);
    ChannelUID channelUID = new ChannelUID(thingUID, channelKey.asString());
    Configuration configuration = new Configuration(Map.of(
      "dib", channelKey.getDib(),
      "vib", channelKey.getVib()
    ));

    ChannelTypeUID channelType;
    String itemType;
    switch (record.getType()) {
      case NUMBER:
      case FLOAT:
        channelType = MBusBindingConstants.CHANNEL_TYPE_NUMBER;
        itemType = CoreItemFactory.NUMBER;
        break;
      case DATE:
      case DATE_TIME:
        channelType = MBusBindingConstants.CHANNEL_TYPE_DATETIME;
        itemType = CoreItemFactory.DATETIME;
        break;
      default:
        channelType = MBusBindingConstants.CHANNEL_TYPE_STRING;
        itemType = CoreItemFactory.STRING;
    }

    return ChannelBuilder.create(channelUID, itemType)
      .withKind(ChannelKind.STATE)
      .withType(channelType)
      .withLabel(RecordLabels.label(record))
      .withConfiguration(configuration)
      .build();
  }

}
