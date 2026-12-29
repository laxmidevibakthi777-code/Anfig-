# Anime Legends Authoritative Multiplayer Server

Zero-dependency Node.js 20+ WebSocket & HTTP server handling:
- Authenticated player sessions (Firebase Auth JWT RS256 signature verification)
- Region-based Quick Match queue
- Custom Room creation & 6-character Room Code joining
- Lobby ready checks & synchronized 3-2-1 match countdown
- Server-authoritative 20 Hz combat simulation, HP/energy/hitbox validation, and map bounds
- Heartbeat RTT tracking, reconnection grace window (20s), and forfeit match results

## Deploy Externally (Cloud Run / VPS)

```bash
cd server
docker build -t anime-legends-server .
# Deploy container with PORT=8080 and FIREBASE_PROJECT_ID=gen-lang-client-0072261309
# Then set the public wss://<your-domain>/ws URL in AI Studio Secrets as MULTIPLAYER_WS_URL
```

## Run Server Tests Locally

```bash
cd server && npm test
```
