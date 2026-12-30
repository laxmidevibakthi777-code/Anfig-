using UnityEngine;

namespace AnimeLegends.Arena
{
    public enum ArenaZone
    {
        CentralPlaza,
        WestBridge,
        WestSakuraTerrace,
        EastBridge,
        EastAutumnTerrace,
        NorthStairs,
        NorthSanctuary,
        SouthStairs,
        SouthCourtyard
    }

    /// <summary>
    /// Exact C# mirror of ArenaWorld.kt and server/src/arenaWorldSim.js for
    /// "Sakura Sky Citadel" (ancient_sky_temple.glb).
    ///
    /// Handedness conversion:
    ///   Server (right-handed Y-up) -> glTFast Unity (left-handed Y-up) negates X:
    ///     unityPos = (-serverX, serverY, serverZ)
    ///     unityYaw = -serverYawDeg
    /// All collision/height queries execute in canonical server coordinates so
    /// visuals, movement, and multiplayer snapshots match exactly.
    /// </summary>
    public static class ArenaCollisionWorld
    {
        public static readonly Vector2 P1SpawnServer = new Vector2(-2.6f, 0.0f);
        public static readonly Vector2 P2SpawnServer = new Vector2(2.6f, 0.0f);
        public const float FighterRadius = 0.48f;
        public const float Gravity = 20.0f;

        private readonly struct CircleCollider
        {
            public readonly float Cx;
            public readonly float Cz;
            public readonly float Radius;
            public CircleCollider(float cx, float cz, float radius)
            {
                Cx = cx;
                Cz = cz;
                Radius = radius;
            }
        }

        private readonly struct BoxCollider
        {
            public readonly float MinX;
            public readonly float MaxX;
            public readonly float MinZ;
            public readonly float MaxZ;
            public readonly float BaseFloor;
            public readonly float Height;
            public BoxCollider(float minX, float maxX, float minZ, float maxZ, float baseFloor, float height)
            {
                MinX = minX;
                MaxX = maxX;
                MinZ = minZ;
                MaxZ = maxZ;
                BaseFloor = baseFloor;
                Height = height;
            }
        }

        private static readonly CircleCollider[] CircleObstacles =
        {
            // Central plaza corner lanterns
            new CircleCollider(-5.0f, -5.0f, 0.45f),
            new CircleCollider(5.0f, -5.0f, 0.45f),
            new CircleCollider(-5.0f, 5.0f, 0.45f),
            new CircleCollider(5.0f, 5.0f, 0.45f),
            // West terrace boulders & bridge lanterns
            new CircleCollider(-14.8f, 3.6f, 1.25f),
            new CircleCollider(-13.9f, 4.2f, 0.72f),
            new CircleCollider(-11.4f, 2.35f, 0.42f),
            new CircleCollider(-11.4f, -2.35f, 0.42f),
            // East terrace boulders & bridge lanterns
            new CircleCollider(14.8f, 3.6f, 1.25f),
            new CircleCollider(13.9f, 4.2f, 0.72f),
            new CircleCollider(11.4f, 2.35f, 0.42f),
            new CircleCollider(11.4f, -2.35f, 0.42f),
            // North Torii gate pillars
            new CircleCollider(-2.6f, -10.9f, 0.42f),
            new CircleCollider(2.6f, -10.9f, 0.42f),
            // Twin guardian statues
            new CircleCollider(-6.8f, -12.6f, 1.45f),
            new CircleCollider(6.8f, -12.6f, 1.45f),
            // South approach stone lanterns
            new CircleCollider(-3.4f, 10.6f, 0.42f),
            new CircleCollider(3.4f, 10.6f, 0.42f),
        };

        private static readonly BoxCollider[] BoxObstacles =
        {
            new BoxCollider(-16.5f, -12.8f, -4.9f, -1.0f, 0.28f, 4.6f), // West Sakura Shrine
            new BoxCollider(12.8f, 16.5f, -4.9f, -1.0f, 0.28f, 4.6f),   // East Autumn Dojo
            new BoxCollider(-4.1f, 4.1f, -18.8f, -14.3f, 1.35f, 9.2f),  // North Pagoda
        };

        public static Vector3 ServerToUnity(float sx, float sy, float sz) => new Vector3(-sx, sy, sz);
        public static Vector3 ServerToUnity(Vector3 serverPos) => new Vector3(-serverPos.x, serverPos.y, serverPos.z);
        public static Vector3 UnityToServer(Vector3 unityPos) => new Vector3(-unityPos.x, unityPos.y, unityPos.z);
        public static float ServerYawToUnityYaw(float serverYawDeg) => -serverYawDeg;
        public static float UnityYawToServerYaw(float unityYawDeg) => -unityYawDeg;

        public static string ZoneLabel(ArenaZone zone) => zone switch
        {
            ArenaZone.CentralPlaza => "CENTRAL PLAZA",
            ArenaZone.WestBridge => "CRIMSON BRIDGE",
            ArenaZone.WestSakuraTerrace => "SAKURA TERRACE",
            ArenaZone.EastBridge => "JADE BRIDGE",
            ArenaZone.EastAutumnTerrace => "AUTUMN DOJO",
            ArenaZone.NorthStairs => "GRAND STAIRS",
            ArenaZone.NorthSanctuary => "SKY SANCTUARY",
            ArenaZone.SouthStairs => "SOUTH STEPS",
            ArenaZone.SouthCourtyard => "SOUTH GATE",
            _ => "SAKURA SKY CITADEL"
        };

        public static ArenaZone ZoneAtServer(float x, float z)
        {
            if (z < -10.8f) return ArenaZone.NorthSanctuary;
            if (z < -6.8f && Mathf.Abs(x) <= 2.9f) return ArenaZone.NorthStairs;
            if (x < -10.8f) return ArenaZone.WestSakuraTerrace;
            if (x < -6.8f && Mathf.Abs(z) <= 2.0f) return ArenaZone.WestBridge;
            if (x > 10.8f) return ArenaZone.EastAutumnTerrace;
            if (x > 6.8f && Mathf.Abs(z) <= 2.0f) return ArenaZone.EastBridge;
            if (z > 9.6f) return ArenaZone.SouthCourtyard;
            if (z > 6.8f && Mathf.Abs(x) <= 2.9f) return ArenaZone.SouthStairs;
            return ArenaZone.CentralPlaza;
        }

        public static bool IsWalkableServer(float x, float z, float margin = 0f)
        {
            float ap = 7.05f - margin;
            float diag = ap * 1.4142f;
            if (Mathf.Abs(x) <= ap && Mathf.Abs(z) <= ap && (Mathf.Abs(x) + Mathf.Abs(z)) <= diag)
                return true;
            if (x >= -10.85f + margin && x <= -6.75f - margin && Mathf.Abs(z) <= 1.50f - margin)
                return true;
            if (x >= -16.15f + margin && x <= -10.75f - margin && Mathf.Abs(z) <= 5.05f - margin)
                return true;
            if (x >= 6.75f + margin && x <= 10.85f - margin && Mathf.Abs(z) <= 1.50f - margin)
                return true;
            if (x >= 10.75f + margin && x <= 16.15f - margin && Mathf.Abs(z) <= 5.05f - margin)
                return true;
            if (Mathf.Abs(x) <= 2.52f - margin && z >= -10.85f + margin && z <= -6.75f - margin)
                return true;
            if (Mathf.Abs(x) <= 9.05f - margin && z >= -17.85f + margin && z <= -10.75f - margin)
                return true;
            if (Mathf.Abs(x) <= 2.50f - margin && z >= 6.75f + margin && z <= 9.65f - margin)
                return true;
            if (Mathf.Abs(x) <= 5.75f - margin && z >= 9.55f + margin && z <= 14.05f - margin)
                return true;
            return false;
        }

        public static float SampleGroundHeightServer(float x, float z)
        {
            if (x >= -10.8f && x <= -6.8f && Mathf.Abs(z) <= 1.9f)
                return BridgeArchY((-6.8f - x) / 4.0f, 0.0f, 0.28f, 0.58f);
            if (x < -10.8f) return 0.28f;
            if (x >= 6.8f && x <= 10.8f && Mathf.Abs(z) <= 1.9f)
                return BridgeArchY((x - 6.8f) / 4.0f, 0.0f, 0.28f, 0.58f);
            if (x > 10.8f) return 0.28f;
            if (z >= -10.8f && z <= -6.8f && Mathf.Abs(x) <= 2.9f)
                return Mathf.Clamp01((-6.8f - z) / 4.0f) * 1.35f;
            if (z < -10.8f) return 1.35f;
            if (z >= 6.8f && z <= 9.6f && Mathf.Abs(x) <= 2.9f)
                return -0.32f * Mathf.Clamp01((z - 6.8f) / 2.8f);
            if (z > 9.6f) return -0.32f;
            return 0.0f;
        }

        public static float SampleGroundHeightUnity(Vector3 unityPos)
        {
            Vector3 s = UnityToServer(unityPos);
            return SampleGroundHeightServer(s.x, s.z);
        }

        public static Vector2 ResolvePositionServer(float nextX, float nextZ, float prevX, float prevZ, float radius = FighterRadius)
        {
            float rx = nextX;
            float rz = nextZ;

            if (!IsWalkableServer(rx, rz))
            {
                if (IsWalkableServer(rx, prevZ)) rz = prevZ;
                else if (IsWalkableServer(prevX, rz)) rx = prevX;
                else
                {
                    float lo = 0f, hi = 1f;
                    for (int i = 0; i < 6; i++)
                    {
                        float mid = (lo + hi) * 0.5f;
                        float tx = prevX + (rx - prevX) * mid;
                        float tz = prevZ + (rz - prevZ) * mid;
                        if (IsWalkableServer(tx, tz)) lo = mid; else hi = mid;
                    }
                    rx = prevX + (rx - prevX) * lo;
                    rz = prevZ + (rz - prevZ) * lo;
                }
            }

            foreach (CircleCollider c in CircleObstacles)
            {
                float dx = rx - c.Cx;
                float dz = rz - c.Cz;
                float minD = c.Radius + radius;
                float d2 = dx * dx + dz * dz;
                if (d2 < minD * minD)
                {
                    float d = Mathf.Sqrt(d2);
                    if (d > 1e-4f)
                    {
                        float push = minD - d;
                        rx += (dx / d) * push;
                        rz += (dz / d) * push;
                    }
                    else
                    {
                        rx += minD;
                    }
                }
            }

            foreach (BoxCollider b in BoxObstacles)
            {
                float closestX = Mathf.Clamp(rx, b.MinX, b.MaxX);
                float closestZ = Mathf.Clamp(rz, b.MinZ, b.MaxZ);
                float dx = rx - closestX;
                float dz = rz - closestZ;
                float d2 = dx * dx + dz * dz;
                if (d2 < radius * radius)
                {
                    float d = Mathf.Sqrt(d2);
                    if (d > 1e-4f)
                    {
                        float push = radius - d;
                        rx += (dx / d) * push;
                        rz += (dz / d) * push;
                    }
                    else
                    {
                        float dLeft = Mathf.Abs(rx - b.MinX);
                        float dRight = Mathf.Abs(b.MaxX - rx);
                        float dTop = Mathf.Abs(rz - b.MinZ);
                        float dBot = Mathf.Abs(b.MaxZ - rz);
                        float m = Mathf.Min(Mathf.Min(dLeft, dRight), Mathf.Min(dTop, dBot));
                        if (m == dLeft) rx = b.MinX - radius;
                        else if (m == dRight) rx = b.MaxX + radius;
                        else if (m == dTop) rz = b.MinZ - radius;
                        else rz = b.MaxZ + radius;
                    }
                }
            }

            return IsWalkableServer(rx, rz) ? new Vector2(rx, rz) : new Vector2(prevX, prevZ);
        }

        public static Vector3 ResolveCameraPositionUnity(Vector3 targetUnity, Vector3 desiredUnity)
        {
            Vector3 targetS = UnityToServer(targetUnity);
            Vector3 desiredS = UnityToServer(desiredUnity);

            const int steps = 14;
            Vector3 lastSafe = desiredS;
            bool blocked = false;
            for (int i = 1; i <= steps; i++)
            {
                float t = (float)i / steps;
                Vector3 sample = Vector3.Lerp(targetS, desiredS, t);
                if (IsCameraBlockedServer(sample.x, sample.y, sample.z))
                {
                    blocked = true;
                    break;
                }
                lastSafe = sample;
            }

            Vector3 resolvedS = blocked ? lastSafe : desiredS;
            float rSq = resolvedS.x * resolvedS.x + resolvedS.z * resolvedS.z;
            if (rSq > 41.5f * 41.5f)
            {
                float s = 41.5f / Mathf.Sqrt(rSq);
                resolvedS.x *= s;
                resolvedS.z *= s;
            }
            float minFloor = Mathf.Max(SampleGroundHeightServer(resolvedS.x, resolvedS.z), -0.35f) + 0.78f;
            resolvedS.y = Mathf.Max(resolvedS.y, minFloor);
            return ServerToUnity(resolvedS);
        }

        private static bool IsCameraBlockedServer(float x, float y, float z)
        {
            float floorY = Mathf.Max(SampleGroundHeightServer(x, z), -0.35f);
            if (y < floorY + 0.72f) return true;
            if (x * x + z * z > 41.5f * 41.5f) return true;

            const float boxPad = 0.62f;
            foreach (BoxCollider b in BoxObstacles)
            {
                if (x >= b.MinX - boxPad && x <= b.MaxX + boxPad &&
                    z >= b.MinZ - boxPad && z <= b.MaxZ + boxPad &&
                    y < b.BaseFloor + b.Height)
                    return true;
            }

            foreach (CircleCollider c in CircleObstacles)
            {
                float obsHeight, baseFloor;
                if (c.Radius >= 1.4f) { obsHeight = 5.6f; baseFloor = 1.35f; }
                else if (c.Radius >= 1.0f) { obsHeight = 3.0f; baseFloor = 0.28f; }
                else if (Mathf.Abs(c.Cx) == 2.6f && c.Cz < -10f) { obsHeight = 5.2f; baseFloor = 1.35f; }
                else continue;

                float padR = c.Radius + 0.55f;
                float dx = x - c.Cx;
                float dz = z - c.Cz;
                if (dx * dx + dz * dz < padR * padR && y < baseFloor + obsHeight)
                    return true;
            }

            return false;
        }

        private static float BridgeArchY(float t, float yStart, float yEnd, float crest)
        {
            float clamped = Mathf.Clamp01(t);
            float baseY = yStart + (yEnd - yStart) * clamped;
            float mid = (yStart + yEnd) * 0.5f;
            return baseY + Mathf.Sin(clamped * Mathf.PI) * (crest - mid);
        }
    }
}
