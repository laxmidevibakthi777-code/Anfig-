using System;
using Newtonsoft.Json;

namespace AnimeLegends.Networking
{
    [Serializable]
    public sealed class ServerEndpointConfig
    {
        [JsonProperty("wsUrl")] public string WsUrl = "UNCONFIGURED";
        [JsonProperty("defaultRegion")] public string DefaultRegion = "ASIA_SE";
    }

    [Serializable]
    public sealed class PacketEnvelope
    {
        [JsonProperty("type")] public string Type;
        [JsonProperty("code")] public string Code;
        [JsonProperty("message")] public string Message;
        [JsonProperty("sessionId")] public string SessionId;
        [JsonProperty("reconnectToken")] public string ReconnectToken;
        [JsonProperty("uid")] public string Uid;
        [JsonProperty("callsign")] public string Callsign;
        [JsonProperty("region")] public string Region;
        [JsonProperty("state")] public string State;
        [JsonProperty("matchSize")] public string MatchSize;
        [JsonProperty("maxPlayers")] public int MaxPlayers;
        [JsonProperty("roomId")] public string RoomId;
        [JsonProperty("roomCode")] public string RoomCode;
        [JsonProperty("status")] public string Status;
        [JsonProperty("countdownSec")] public int CountdownSec;
        [JsonProperty("queuePosition")] public int QueuePosition;
        [JsonProperty("reconnecting")] public bool Reconnecting;
        [JsonProperty("graceSec")] public int GraceSec;
        [JsonProperty("ts")] public long Ts;
        [JsonProperty("serverTimeMs")] public long ServerTimeMs;
        [JsonProperty("winnerSlot")] public int WinnerSlot;
        [JsonProperty("winnerTeam")] public int WinnerTeam;
        [JsonProperty("winnerUid")] public string WinnerUid;
        [JsonProperty("winnerCallsign")] public string WinnerCallsign;
        [JsonProperty("reason")] public string Reason;
        [JsonProperty("durationSec")] public float DurationSec;
        [JsonProperty("players")] public RoomPlayerDto[] Players;
        [JsonProperty("snapshot")] public MatchSnapshotDto Snapshot;
        [JsonProperty("p1")] public FighterSnapshotDto P1;
        [JsonProperty("p2")] public FighterSnapshotDto P2;
        [JsonProperty("fighters")] public FighterSnapshotDto[] Fighters;
        [JsonProperty("tick")] public int Tick;
        [JsonProperty("roundTimeSec")] public int RoundTimeSec;
        [JsonProperty("elapsedSec")] public float ElapsedSec;
        [JsonProperty("matchPhase")] public string MatchPhase;
        [JsonProperty("finishReason")] public string FinishReason;
        [JsonProperty("lastHitEvent")] public HitEventDto LastHitEvent;
    }

    [Serializable]
    public sealed class RoomPlayerDto
    {
        [JsonProperty("slot")] public int Slot;
        [JsonProperty("team")] public int Team;
        [JsonProperty("uid")] public string Uid;
        [JsonProperty("callsign")] public string Callsign;
        [JsonProperty("fighterId")] public string FighterId;
        [JsonProperty("ready")] public bool Ready;
        [JsonProperty("wantsRematch")] public bool WantsRematch;
        [JsonProperty("connected")] public bool Connected;
    }

    [Serializable]
    public sealed class HitEventDto
    {
        [JsonProperty("id")] public int Id;
        [JsonProperty("damage")] public float Damage;
        [JsonProperty("type")] public string Type;
        [JsonProperty("defenderSlot")] public int DefenderSlot;
        [JsonProperty("comboCount")] public int ComboCount;
        [JsonProperty("worldX")] public float WorldX;
        [JsonProperty("worldY")] public float WorldY;
    }

    [Serializable]
    public sealed class MatchSnapshotDto
    {
        [JsonProperty("tick")] public int Tick;
        [JsonProperty("roundTimeSec")] public int RoundTimeSec;
        [JsonProperty("elapsedSec")] public float ElapsedSec;
        [JsonProperty("matchPhase")] public string MatchPhase;
        [JsonProperty("winnerSlot")] public int WinnerSlot;
        [JsonProperty("winnerTeam")] public int WinnerTeam;
        [JsonProperty("finishReason")] public string FinishReason;
        [JsonProperty("p1")] public FighterSnapshotDto P1;
        [JsonProperty("p2")] public FighterSnapshotDto P2;
        [JsonProperty("fighters")] public FighterSnapshotDto[] Fighters;
        [JsonProperty("lastHitEvent")] public HitEventDto LastHitEvent;
    }

    [Serializable]
    public sealed class FighterSnapshotDto
    {
        [JsonProperty("slot")] public int Slot;
        [JsonProperty("team")] public int Team;
        [JsonProperty("fighterId")] public string FighterId;
        [JsonProperty("hp")] public float Hp;
        [JsonProperty("maxHp")] public float MaxHp;
        [JsonProperty("energy")] public float Energy;
        [JsonProperty("x")] public float X;
        [JsonProperty("y")] public float Y;
        [JsonProperty("z")] public float Z;
        [JsonProperty("yawDeg")] public float YawDeg;
        [JsonProperty("state")] public string State;
        [JsonProperty("animState")] public string AnimState;
        [JsonProperty("comboStep")] public int ComboStep;
        [JsonProperty("shieldActive")] public bool ShieldActive;
        [JsonProperty("shieldCooldownSec")] public float ShieldCooldownSec;
        [JsonProperty("specialCooldownSec")] public float SpecialCooldownSec;
        [JsonProperty("comboCount")] public int ComboCount;
        [JsonProperty("maxCombo")] public int MaxCombo;
        [JsonProperty("dodgeReady")] public bool DodgeReady;
    }
}
