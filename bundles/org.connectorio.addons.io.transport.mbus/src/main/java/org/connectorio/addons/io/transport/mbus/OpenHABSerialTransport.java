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
package org.connectorio.addons.io.transport.mbus;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Objects;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import org.connectorio.pdk.transport.SerialSettings;
import org.connectorio.pdk.transport.SerialTransport;
import org.connectorio.pdk.transport.TransportListener;
import org.openhab.core.io.transport.serial.PortInUseException;
import org.openhab.core.io.transport.serial.SerialPort;
import org.openhab.core.io.transport.serial.SerialPortIdentifier;
import org.openhab.core.io.transport.serial.SerialPortManager;
import org.openhab.core.io.transport.serial.UnsupportedCommOperationException;

/**
 * Serial port accessed through openHAB serial transport. A single thread reads the port and calls the listener.
 * Based on PureJavaCommTransport of ConnectorIO PDK.
 */
public class OpenHABSerialTransport implements SerialTransport {

  private static final String OWNER = "connectorio-mbus";
  private static final int OPEN_TIMEOUT = 2000;
  // the reader notices within this time that the port is about to be closed
  private static final int READ_TIMEOUT = 100;
  private static final int CLOSE_TIMEOUT = 2000;
  // the port of a removed adapter returns immediately without any data
  private static final int MAXIMUM_EMPTY_READS = 50;
  private static final long EMPTY_READ_NANOS = TimeUnit.MILLISECONDS.toNanos(READ_TIMEOUT) / 10;

  private final SerialPortManager serialPortManager;
  private final String portName;
  private final ThreadFactory threadFactory;

  private SerialSettings settings = new SerialSettings(9600, 8, SerialSettings.Parity.NONE, SerialSettings.StopBits.ONE);
  private SerialPort port;
  private OutputStream output;
  private Thread reader;
  private volatile boolean open;

  public OpenHABSerialTransport(SerialPortManager serialPortManager, String portName) {
    this(serialPortManager, portName, runnable -> {
      Thread thread = new Thread(runnable, "mbus-serial-" + portName);
      thread.setDaemon(true);
      return thread;
    });
  }

  public OpenHABSerialTransport(SerialPortManager serialPortManager, String portName, ThreadFactory threadFactory) {
    this.serialPortManager = Objects.requireNonNull(serialPortManager, "serialPortManager");
    this.portName = Objects.requireNonNull(portName, "portName");
    this.threadFactory = Objects.requireNonNull(threadFactory, "threadFactory");
  }

  @Override
  public synchronized void open(TransportListener listener) throws IOException {
    if (port != null) {
      throw new IOException("Port " + portName + " is already open");
    }
    port = openPort();
    try {
      apply(settings);
      port.enableReceiveTimeout(READ_TIMEOUT);
      InputStream input = port.getInputStream();
      output = port.getOutputStream();
      open = true;
      reader = threadFactory.newThread(() -> read(input, listener));
      reader.start();
    } catch (UnsupportedCommOperationException e) {
      release();
      throw new IOException("Port " + portName + " does not support timeouts", e);
    } catch (IOException | RuntimeException e) {
      release();
      throw e;
    }
  }

  private SerialPort openPort() throws IOException {
    SerialPortIdentifier identifier = serialPortManager.getIdentifier(portName);
    if (identifier == null) {
      throw new IOException("There is no port " + portName);
    }
    try {
      return identifier.open(OWNER, OPEN_TIMEOUT);
    } catch (PortInUseException e) {
      throw new IOException("Port " + portName + " is used by another application", e);
    }
  }

  private void read(InputStream input, TransportListener listener) {
    byte[] data = new byte[256];
    int emptyReads = 0;
    try {
      while (open) {
        long start = System.nanoTime();
        int length = input.read(data, 0, data.length);
        if (length > 0) {
          emptyReads = 0;
          listener.received(data, 0, length);
        } else if (length < 0) {
          throw new IOException("Port " + portName + " was disconnected");
        } else if (System.nanoTime() - start >= EMPTY_READ_NANOS) {
          emptyReads = 0;
        } else if (++emptyReads >= MAXIMUM_EMPTY_READS) {
          throw new IOException("Port " + portName + " was disconnected");
        }
      }
    } catch (IOException | RuntimeException e) {
      if (open) {
        open = false;
        listener.failed(e instanceof IOException ? (IOException) e : new IOException("Unable to read port " + portName, e));
      }
    }
  }

  @Override
  public void write(byte[] data, int offset, int length) throws IOException {
    OutputStream target;
    synchronized (this) {
      checkOpen();
      target = output;
    }
    target.write(data, offset, length);
    target.flush();
  }

  @Override
  public synchronized void configure(SerialSettings settings) throws IOException {
    if (open) {
      output.flush();
      apply(settings);
    }
    this.settings = settings;
  }

  private void apply(SerialSettings settings) throws IOException {
    try {
      port.setSerialPortParams(settings.getBaudRate(), settings.getDataBits(), stopBits(settings.getStopBits()), parity(settings.getParity()));
    } catch (UnsupportedCommOperationException e) {
      throw new IOException("Port " + portName + " does not support " + settings, e);
    }
  }

  private static int stopBits(SerialSettings.StopBits stopBits) {
    switch (stopBits) {
      case ONE:
        return SerialPort.STOPBITS_1;
      case ONE_AND_HALF:
        return SerialPort.STOPBITS_1_5;
      default:
        return SerialPort.STOPBITS_2;
    }
  }

  private static int parity(SerialSettings.Parity parity) {
    switch (parity) {
      case EVEN:
        return SerialPort.PARITY_EVEN;
      case ODD:
        return SerialPort.PARITY_ODD;
      case MARK:
        return SerialPort.PARITY_MARK;
      case SPACE:
        return SerialPort.PARITY_SPACE;
      default:
        return SerialPort.PARITY_NONE;
    }
  }

  @Override
  public synchronized SerialSettings getSettings() {
    return settings;
  }

  @Override
  public synchronized void setRts(boolean on) throws IOException {
    checkOpen();
    port.setRTS(on);
  }

  @Override
  public synchronized void setDtr(boolean on) throws IOException {
    checkOpen();
    port.setDTR(on);
  }

  private void checkOpen() throws IOException {
    if (!open) {
      throw new IOException("Port " + portName + " is not open");
    }
  }

  @Override
  public boolean isOpen() {
    return open;
  }

  @Override
  public synchronized void close() {
    if (port == null) {
      return;
    }
    open = false;
    if (reader != null && reader != Thread.currentThread()) {
      try {
        reader.join(CLOSE_TIMEOUT);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
    release();
  }

  private void release() {
    open = false;
    port.close();
    port = null;
    output = null;
    reader = null;
  }

  @Override
  public String toString() {
    return "OpenHABSerialTransport [" + portName + " " + settings + "]";
  }

}
