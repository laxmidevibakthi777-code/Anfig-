using System;
using System.Threading.Tasks;
using AnimeLegends.Core;
using Newtonsoft.Json;
using UnityEngine;

namespace AnimeLegends.Networking
{
    /// <summary>
    /// Persistent singleton managing the live Node.js WebSocket connection,
    /// authentication (hello / resume_session), 1v1 & 2v2 matchmaking, room
    /// create/join/ready/leave, heartbeat pings, and 20 Hz combat input streaming.
    /// Reads server URL strictly from Assets/StreamingAssets/config.json.
    /// </summary>
    public sealed class MultiplayerManager : MonoBehaviour
    {
        public static MultiplayerManager Instance { get; private set; }

        public string ConfiguredWsUrl { get; private set; } = "UNCONFIGURED";
        public bool IsConfigured => !string.IsNullOrWhiteSpace(ConfiguredWsUrl) &&
            !ConfiguredWsUrl.Equals("UNCONFIGURED", StringComparison.OrdinalIgnoreCase);

        public bool IsConnected => _ws != null && _ws.IsConnected;
        public bool IsAuthenticated { get; private set; }
        public string SessionId { get; private set; }
        public string ReconnectToken { get; private set; }
        public string LocalUid { get; private set; }
        public int LocalSlot { get; private set; } = 1;
        public int LocalTeam { get; private set; } = 1;
        public PacketEnvelope CurrentRoom { get; private set; }
        public PacketEnvelope LastMatchStarted { get; private set; }
        public PacketEnvelope LatestSnapshot { get; private set; }
        public string LastStatusMessage { get; private set; } = "Offline — configure wsUrl in config.json";
        public int PingMs { get; private set; }

        public event Action<string> OnStatusChanged;
        public event Action<PacketEnvelope> OnRoomStateUpdated;
        public event Action OnRoomLeft;
        public event Action<PacketEnvelope> OnMatchStarting;
        public event Action<PacketEnvelope> OnMatchStarted;
        public event Action<PacketEnvelope> OnMatchSnapshot;
        public event Action<PacketEnvelope> OnMatchResults;

        private MultiplayerWebSocketClient _ws;
        private float _pingTimer;
        private int _actionToken;
        private int _jumpToken;
        private int _dodgeToken;
        private int _shieldToken;

        public static MultiplayerManager EnsureInstance()
        {
            if (Instance != null) return Instance;
            var go = new GameObject("MultiplayerManager");
            DontDestroyOnLoad(go);
            Instance = go.AddComponent<MultiplayerManager>();
            return Instance;
        }

        private async void Awake()
        {
            if (Instance != null && Instance != this)
            {
                Destroy(gameObject);
                return;
            }
            Instance = this;
            DontDestroyOnLoad(gameObject);

            _ws = new MultiplayerWebSocketClient();
            _ws.OnRawJsonMessage += HandleIncomingJson;
            _ws.OnDisconnected += reason =>
            {
                IsAuthenticated = false;
                SetStatus($"Disconnected: {reason}");
            };
            _ws.OnError += err => SetStatus($"Network error: {err}");

            await LoadConfigAsync();
        }

        private async Task LoadConfigAsync()
        {
            try
            {
                byte[] data = await StreamingAssetLoader.LoadBytesAsync("config.json");
                string json = System.Text.Encoding.UTF8.GetString(data);
                var cfg = JsonConvert.DeserializeObject<ServerEndpointConfig>(json);
                if (cfg != null && !string.IsNullOrWhiteSpace(cfg.WsUrl))
                {
                    ConfiguredWsUrl = cfg.WsUrl.Trim();
                }

                string overrideUrl = PlayerSessionState.ServerUrlOverride;
                if (!string.IsNullOrEmpty(overrideUrl))
                {
                    ConfiguredWsUrl = overrideUrl;
                }

                SetStatus(IsConfigured
                    ? $"Server ready: {ConfiguredWsUrl}"
                    : "Server URL not configured (tap SERVER & SIGN-IN below or edit config.json).");
            }
            catch (Exception ex)
            {
                string overrideUrl = PlayerSessionState.ServerUrlOverride;
                if (!string.IsNullOrEmpty(overrideUrl))
                {
                    ConfiguredWsUrl = overrideUrl;
                    SetStatus($"Server ready: {ConfiguredWsUrl}");
                }
                else
                {
                    SetStatus($"Config unavailable: {ex.Message}");
                }
            }
        }

        public bool SetServerUrlOverride(string rawUrl)
        {
            string clean = PlayerSessionState.SanitizeWsUrl(rawUrl);
            if (string.IsNullOrEmpty(clean))
            {
                SetStatus("Enter a valid wss:// (or ws://) server URL.");
                return false;
            }
            PlayerSessionState.ServerUrlOverride = clean;
            ConfiguredWsUrl = clean;
            SetStatus($"Server URL saved: {ConfiguredWsUrl}");
            return true;
        }

        public async Task DisconnectAsync()
        {
            if (_ws != null)
            {
                await _ws.DisconnectAsync();
            }
            IsAuthenticated = false;
            CurrentRoom = null;
            LastMatchStarted = null;
            LatestSnapshot = null;
            SetStatus("Disconnected.");
            OnRoomLeft?.Invoke();
        }

        public async Task<bool> ConnectAndAuthenticateAsync(string idToken)
        {
            if (!IsConfigured)
            {
                SetStatus("Cannot connect: deploy /server and set wss:// URL in config.json.");
                return false;
            }

            try
            {
                SetStatus("Connecting to multiplayer server...");
                await _ws.ConnectAsync(ConfiguredWsUrl);

                if (!string.IsNullOrEmpty(SessionId) && !string.IsNullOrEmpty(ReconnectToken))
                {
                    await _ws.SendJsonAsync(new
                    {
                        type = "resume_session",
                        sessionId = SessionId,
                        reconnectToken = ReconnectToken,
                        idToken,
                        callsign = PlayerSessionState.Callsign,
                        fighterId = PlayerSessionState.SelectedFighterId,
                        region = PlayerSessionState.Region
                    });
                }
                else
                {
                    await _ws.SendJsonAsync(new
                    {
                        type = "hello",
                        idToken,
                        callsign = PlayerSessionState.Callsign,
                        fighterId = PlayerSessionState.SelectedFighterId,
                        region = PlayerSessionState.Region
                    });
                }
                return true;
            }
            catch (Exception ex)
            {
                SetStatus($"Connection failed: {ex.Message}");
                return false;
            }
        }

        public Task CreateRoomAsync(GameModeSelection mode, bool isPrivate = false)
        {
            string matchSize = mode == GameModeSelection.Online2v2 ? "2V2" : "1V1";
            return SendAuthenticatedAsync(new
            {
                type = "create_room",
                region = PlayerSessionState.Region,
                fighterId = PlayerSessionState.SelectedFighterId,
                callsign = PlayerSessionState.Callsign,
                matchSize,
                isPrivate
            });
        }

        public Task JoinRoomAsync(string roomCode)
        {
            return SendAuthenticatedAsync(new
            {
                type = "join_room",
                roomCode = (roomCode ?? string.Empty).Trim().ToUpperInvariant(),
                fighterId = PlayerSessionState.SelectedFighterId,
                callsign = PlayerSessionState.Callsign
            });
        }

        public Task JoinMatchmakingAsync(GameModeSelection mode)
        {
            string matchSize = mode == GameModeSelection.Online2v2 ? "2V2" : "1V1";
            return SendAuthenticatedAsync(new
            {
                type = "matchmaking_join",
                region = PlayerSessionState.Region,
                fighterId = PlayerSessionState.SelectedFighterId,
                callsign = PlayerSessionState.Callsign,
                matchSize
            });
        }

        public Task SetReadyAsync(bool ready) => SendAuthenticatedAsync(new { type = "set_ready", ready });
        public Task SetFighterAsync(string fighterId) => SendAuthenticatedAsync(new { type = "set_fighter", fighterId });
        public Task LeaveRoomAsync() => SendAuthenticatedAsync(new { type = "leave_room" });
        public Task RequestRematchAsync() => SendAuthenticatedAsync(new { type = "rematch_request" });

        public Task SendCombatInputAsync(float moveX, float moveZ, bool isBlocking, string action, bool jump, bool dodge, bool shield)
        {
            if (!string.IsNullOrEmpty(action) && action != "NONE") _actionToken++;
            if (jump) _jumpToken++;
            if (dodge) _dodgeToken++;
            if (shield) _shieldToken++;

            return SendAuthenticatedAsync(new
            {
                type = "input",
                moveX,
                moveZ,
                isBlocking,
                isChargingAttack = false,
                action = string.IsNullOrEmpty(action) ? "NONE" : action,
                actionToken = _actionToken,
                jumpToken = _jumpToken,
                dodgeToken = _dodgeToken,
                shieldToken = _shieldToken
            });
        }

        private async Task SendAuthenticatedAsync(object payload)
        {
            if (!IsConnected || !IsAuthenticated)
            {
                SetStatus(IsConfigured
                    ? "Connect & sign in before starting online actions."
                    : "Server URL not configured (set wss:// wsUrl in config.json).");
                return;
            }
            try
            {
                await _ws.SendJsonAsync(payload);
            }
            catch (Exception ex)
            {
                SetStatus($"Send failed: {ex.Message}");
            }
        }

        private void Update()
        {
            _ws?.DrainMainThreadQueues();

            if (IsConnected)
            {
                _pingTimer += Time.unscaledDeltaTime;
                if (_pingTimer >= 5.0f)
                {
                    _pingTimer = 0f;
                    long nowMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
                    _ = _ws.SendJsonAsync(new { type = "ping", ts = nowMs });
                }
            }
        }

        private void HandleIncomingJson(string json)
        {
            PacketEnvelope pkt;
            try
            {
                pkt = JsonConvert.DeserializeObject<PacketEnvelope>(json);
            }
            catch (Exception ex)
            {
                Debug.LogWarning($"[MultiplayerManager] Malformed packet: {ex.Message}");
                return;
            }

            if (pkt == null || string.IsNullOrEmpty(pkt.Type)) return;

            switch (pkt.Type)
            {
                case "pong":
                    long nowMs = DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();
                    PingMs = Mathf.Max(1, (int)(nowMs - pkt.Ts));
                    break;
                case "welcome":
                case "session_resumed":
                    SessionId = pkt.SessionId;
                    ReconnectToken = pkt.ReconnectToken;
                    if (!string.IsNullOrEmpty(pkt.Uid)) LocalUid = pkt.Uid;
                    IsAuthenticated = true;
                    SetStatus(pkt.Type == "session_resumed" ? "Session reconnected!" : "Connected & authenticated.");
                    break;
                case "auth_error":
                    IsAuthenticated = false;
                    SetStatus($"Auth error: {pkt.Message}");
                    break;
                case "error":
                    SetStatus($"Server: {pkt.Message}");
                    break;
                case "matchmaking_status":
                    SetStatus(pkt.Message ?? $"Matchmaking: {pkt.State}");
                    break;
                case "room_state":
                    CurrentRoom = pkt;
                    UpdateLocalSlotFromPlayers(pkt.Players);
                    SetStatus($"Room {pkt.RoomCode} ({pkt.MatchSize}) — {pkt.Players?.Length ?? 0}/{pkt.MaxPlayers} players [{pkt.Status}]");
                    OnRoomStateUpdated?.Invoke(pkt);
                    break;
                case "room_left":
                    CurrentRoom = null;
                    LastMatchStarted = null;
                    LatestSnapshot = null;
                    LocalSlot = 1;
                    LocalTeam = 1;
                    SetStatus("Left room.");
                    OnRoomLeft?.Invoke();
                    break;
                case "opponent_connection_status":
                    SetStatus(pkt.Message ?? (pkt.Reconnecting ? "Player reconnecting..." : "Player reconnected."));
                    break;
                case "match_starting":
                    SetStatus($"Match starting in {pkt.CountdownSec}...");
                    OnMatchStarting?.Invoke(pkt);
                    break;
                case "match_started":
                    LastMatchStarted = pkt;
                    LatestSnapshot = pkt;
                    UpdateLocalSlotFromPlayers(pkt.Players);
                    SetStatus("Match live!");
                    OnMatchStarted?.Invoke(pkt);
                    break;
                case "match_snapshot":
                    LatestSnapshot = pkt;
                    OnMatchSnapshot?.Invoke(pkt);
                    break;
                case "match_results":
                    SetStatus($"Match finished: {pkt.Reason}");
                    OnMatchResults?.Invoke(pkt);
                    break;
            }
        }

        private void UpdateLocalSlotFromPlayers(RoomPlayerDto[] players)
        {
            if (players == null || string.IsNullOrEmpty(LocalUid)) return;
            foreach (RoomPlayerDto p in players)
            {
                if (p != null && string.Equals(p.Uid, LocalUid, StringComparison.Ordinal))
                {
                    LocalSlot = p.Slot > 0 ? p.Slot : 1;
                    LocalTeam = p.Team > 0 ? p.Team : (LocalSlot <= 2 ? 1 : 2);
                    return;
                }
            }
        }

        private void SetStatus(string msg)
        {
            LastStatusMessage = msg;
            OnStatusChanged?.Invoke(msg);
        }

        private void OnDestroy()
        {
            _ws?.Dispose();
        }
    }
}
