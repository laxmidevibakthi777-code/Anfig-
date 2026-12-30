using AnimeLegends.Arena;
using AnimeLegends.Core;
using NUnit.Framework;
using UnityEngine;

namespace AnimeLegends.Tests
{
    public sealed class ArenaCollisionWorldTests
    {
        [Test]
        public void CoordinateConversion_IsSymmetric()
        {
            var serverPt = new Vector3(12.5f, 2.25f, -7.75f);
            Vector3 unityPt = ArenaCollisionWorld.ServerToUnity(serverPt);
            Vector3 roundTrip = ArenaCollisionWorld.UnityToServer(unityPt);

            Assert.AreEqual(serverPt.x, roundTrip.x, 0.001f);
            Assert.AreEqual(serverPt.y, roundTrip.y, 0.001f);
            Assert.AreEqual(serverPt.z, roundTrip.z, 0.001f);
        }

        [Test]
        public void YawConversion_NegatesForGlTfastHandedness()
        {
            Assert.AreEqual(-90f, ArenaCollisionWorld.ServerYawToUnityYaw(90f), 0.001f);
            Assert.AreEqual(45f, ArenaCollisionWorld.ServerYawToUnityYaw(-45f), 0.001f);
        }

        [Test]
        public void CenterSpawn_IsCentralPlazaWithPositiveGround()
        {
            ArenaZone zone = ArenaCollisionWorld.ZoneAtServer(0f, 0f);
            float y = ArenaCollisionWorld.SampleGroundHeightServer(0f, 0f);

            Assert.AreEqual(ArenaZone.CentralPlaza, zone);
            Assert.GreaterOrEqual(y, 0f);
        }

        [Test]
        public void ResolvePosition_ClampsFarOutOfBoundsToWalkableArena()
        {
            Vector2 resolved = ArenaCollisionWorld.ResolvePositionServer(200f, -200f, 0f, 0f);
            Assert.Less(Mathf.Abs(resolved.x), 80f);
            Assert.Less(Mathf.Abs(resolved.y), 80f);
        }

        [Test]
        public void SanitizeCallsign_TrimsAndStripsNonAscii()
        {
            string clean = PlayerSessionState.SanitizeCallsign("  Kairo🔥Legend1234567890  ");
            Assert.LessOrEqual(clean.Length, 18);
            Assert.IsFalse(clean.Contains("🔥"));
        }

        [Test]
        public void SanitizeWsUrl_AcceptsOnlyWsOrWss()
        {
            Assert.AreEqual(string.Empty, PlayerSessionState.SanitizeWsUrl("UNCONFIGURED"));
            Assert.AreEqual(string.Empty, PlayerSessionState.SanitizeWsUrl("https://example.com"));
            Assert.AreEqual("wss://arena.example.com/ws", PlayerSessionState.SanitizeWsUrl("  wss://arena.example.com/ws  "));
        }
    }
}
