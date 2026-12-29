import crypto from "node:crypto";

const WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
const MAX_PAYLOAD_BYTES = 64 * 1024;

export class WsSocket {
  constructor(socket, request) {
    this.socket = socket;
    this.request = request;
    this.id = crypto.randomUUID();
    this.closed = false;
    this.buffer = Buffer.alloc(0);
    this.fragmentOpcode = null;
    this.fragmentChunks = [];
    this.onMessage = null;
    this.onClose = null;
    this.onPong = null;
    this.onError = null;

    this.socket.setNoDelay(true);
    this.socket.on("data", (chunk) => this.#handleData(chunk));
    this.socket.on("end", () => this.#emitClose(1000, "remote end"));
    this.socket.on("close", () => this.#emitClose(1006, "socket closed"));
    this.socket.on("error", (err) => {
      if (this.onError) this.onError(err);
      this.#emitClose(1006, err.message || "socket error");
    });
  }

  sendJson(payload) {
    return this.sendText(JSON.stringify(payload));
  }

  sendText(text) {
    if (this.closed || this.socket.destroyed) return false;
    const data = Buffer.from(text, "utf8");
    return this.#writeFrame(0x1, data);
  }

  ping(payload = Buffer.alloc(0)) {
    if (this.closed || this.socket.destroyed) return false;
    return this.#writeFrame(0x9, payload);
  }

  close(code = 1000, reason = "") {
    if (this.closed) return;
    const reasonBuf = Buffer.from(reason.slice(0, 100), "utf8");
    const framePayload = Buffer.alloc(2 + reasonBuf.length);
    framePayload.writeUInt16BE(code, 0);
    reasonBuf.copy(framePayload, 2);
    this.#writeFrame(0x8, framePayload);
    this.#emitClose(code, reason);
    try {
      this.socket.end();
    } catch {
      // ignore
    }
  }

  #writeFrame(opcode, payload) {
    const len = payload.length;
    let header;
    if (len < 126) {
      header = Buffer.alloc(2);
      header[0] = 0x80 | opcode;
      header[1] = len;
    } else if (len < 65536) {
      header = Buffer.alloc(4);
      header[0] = 0x80 | opcode;
      header[1] = 126;
      header.writeUInt16BE(len, 2);
    } else {
      header = Buffer.alloc(10);
      header[0] = 0x80 | opcode;
      header[1] = 127;
      header.writeBigUInt64BE(BigInt(len), 2);
    }
    try {
      this.socket.write(Buffer.concat([header, payload]));
      return true;
    } catch {
      return false;
    }
  }

  #handleData(chunk) {
    if (this.closed) return;
    this.buffer = Buffer.concat([this.buffer, chunk]);

    while (this.buffer.length >= 2) {
      const b0 = this.buffer[0];
      const b1 = this.buffer[1];
      const fin = (b0 & 0x80) !== 0;
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let payloadLen = b1 & 0x7f;
      let offset = 2;

      if (!masked) {
        this.close(1002, "Client frames must be masked");
        return;
      }
      if (payloadLen === 126) {
        if (this.buffer.length < 4) return;
        payloadLen = this.buffer.readUInt16BE(2);
        offset = 4;
      } else if (payloadLen === 127) {
        if (this.buffer.length < 10) return;
        const bigLen = this.buffer.readBigUInt64BE(2);
        if (bigLen > BigInt(MAX_PAYLOAD_BYTES)) {
          this.close(1009, "Payload too large");
          return;
        }
        payloadLen = Number(bigLen);
        offset = 10;
      }

      if (payloadLen > MAX_PAYLOAD_BYTES) {
        this.close(1009, "Payload too large");
        return;
      }

      const frameTotal = offset + 4 + payloadLen;
      if (this.buffer.length < frameTotal) return;

      const maskKey = this.buffer.subarray(offset, offset + 4);
      const maskedPayload = this.buffer.subarray(offset + 4, frameTotal);
      const payload = Buffer.allocUnsafe(payloadLen);
      for (let i = 0; i < payloadLen; i++) {
        payload[i] = maskedPayload[i] ^ maskKey[i & 3];
      }
      this.buffer = this.buffer.subarray(frameTotal);

      if (opcode === 0x8) {
        const closeCode = payload.length >= 2 ? payload.readUInt16BE(0) : 1000;
        const closeReason = payload.length > 2 ? payload.subarray(2).toString("utf8") : "";
        this.close(closeCode, closeReason);
        return;
      }
      if (opcode === 0x9) {
        this.#writeFrame(0xA, payload);
        continue;
      }
      if (opcode === 0xA) {
        if (this.onPong) this.onPong();
        continue;
      }

      if (opcode === 0x1 || opcode === 0x2) {
        if (fin) {
          if (this.onMessage) this.onMessage(payload.toString("utf8"));
        } else {
          this.fragmentOpcode = opcode;
          this.fragmentChunks = [payload];
        }
      } else if (opcode === 0x0 && this.fragmentOpcode !== null) {
        this.fragmentChunks.push(payload);
        const total = this.fragmentChunks.reduce((acc, c) => acc + c.length, 0);
        if (total > MAX_PAYLOAD_BYTES) {
          this.close(1009, "Fragmented message too large");
          return;
        }
        if (fin) {
          const full = Buffer.concat(this.fragmentChunks);
          this.fragmentOpcode = null;
          this.fragmentChunks = [];
          if (this.onMessage) this.onMessage(full.toString("utf8"));
        }
      }
    }
  }

  #emitClose(code, reason) {
    if (this.closed) return;
    this.closed = true;
    if (this.onClose) this.onClose(code, reason);
  }
}

export function attachWebSocketUpgrade(httpServer, { path = "/ws", onConnection }) {
  httpServer.on("upgrade", (req, socket, head) => {
    const reqUrl = new URL(req.url || "/", "http://localhost");
    if (reqUrl.pathname !== path) {
      socket.write("HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n");
      socket.destroy();
      return;
    }

    const key = req.headers["sec-websocket-key"];
    const version = req.headers["sec-websocket-version"];
    if (!key || version !== "13") {
      socket.write("HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n");
      socket.destroy();
      return;
    }

    const accept = crypto
      .createHash("sha1")
      .update(key + WS_GUID)
      .digest("base64");

    socket.write(
      [
        "HTTP/1.1 101 Switching Protocols",
        "Upgrade: websocket",
        "Connection: Upgrade",
        `Sec-WebSocket-Accept: ${accept}`,
        "\r\n",
      ].join("\r\n"),
    );

    const ws = new WsSocket(socket, req);
    if (head && head.length > 0) {
      socket.unshift(head);
    }
    onConnection(ws, req);
  });
}
