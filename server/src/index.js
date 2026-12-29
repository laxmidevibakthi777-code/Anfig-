import http from "node:http";
import { pathToFileURL } from "node:url";
import { attachWebSocketUpgrade } from "./wsProtocol.js";
import { AuthVerifier } from "./authVerifier.js";
import { GameServer } from "./gameServer.js";

export function startMultiplayerServer({
  port = process.env.PORT !== undefined && process.env.PORT !== "" ? Number(process.env.PORT) : 8080,
  host = process.env.HOST || "0.0.0.0",
  projectId = process.env.FIREBASE_PROJECT_ID || "gen-lang-client-0072261309",
  allowDevTokens = process.env.ALLOW_DEV_TOKENS === "true",
} = {}) {
  const authVerifier = new AuthVerifier({ projectId, allowDevTokens });
  const gameServer = new GameServer({ authVerifier });

  const httpServer = http.createServer((req, res) => {
    const reqUrl = new URL(req.url || "/", "http://localhost");
    if (req.method === "GET" && reqUrl.pathname === "/health") {
      const stats = gameServer.getHealthStats();
      res.writeHead(200, { "Content-Type": "application/json" });
      res.end(JSON.stringify(stats));
      return;
    }
    res.writeHead(404, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ error: "Not found. Connect via WebSocket at /ws." }));
  });

  attachWebSocketUpgrade(httpServer, {
    path: "/ws",
    onConnection: (ws, req) => gameServer.attachConnection(ws, req),
  });

  gameServer.start();

  return new Promise((resolve, reject) => {
    httpServer.once("error", reject);
    httpServer.listen(port, host, () => {
      const address = httpServer.address();
      const boundPort = typeof address === "object" && address ? address.port : port;
      resolve({
        httpServer,
        gameServer,
        port: boundPort,
        wsUrl: `ws://127.0.0.1:${boundPort}/ws`,
        close: () =>
          new Promise((done) => {
            gameServer.stop();
            httpServer.close(() => done());
          }),
      });
    });
  });
}

// Run standalone when invoked directly (`node src/index.js`)
const isMain = process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href;
if (isMain) {
  const instance = await startMultiplayerServer();
  console.log(
    `[Anime Legends Server] Listening on 0.0.0.0:${instance.port} (/ws & /health). ` +
      `allowDevTokens=${process.env.ALLOW_DEV_TOKENS === "true"}`,
  );
  const shutdown = async () => {
    console.log("[Anime Legends Server] Shutting down gracefully...");
    await instance.close();
    process.exit(0);
  };
  process.on("SIGINT", shutdown);
  process.on("SIGTERM", shutdown);
}
