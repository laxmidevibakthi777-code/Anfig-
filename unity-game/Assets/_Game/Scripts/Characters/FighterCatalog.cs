using System;
using UnityEngine;

namespace AnimeLegends.Characters
{
    public enum FighterElement
    {
        Solar,
        Storm,
        Frost
    }

    public sealed class FighterProfile
    {
        public string Id { get; }
        public string Name { get; }
        public string Codename { get; }
        public string GlbRelativePath { get; }
        public FighterElement Element { get; }
        public Color AccentColor { get; }
        public float WalkSpeed { get; }
        public float RunSpeed { get; }
        public float SprintSpeed { get; }
        public float Acceleration { get; }
        public float Deceleration { get; }
        public float JumpVelocity { get; }
        public float DodgeSpeed { get; }
        public float DodgeCooldownSec { get; }
        public float SpecialCost { get; }
        public float SpecialCooldownSec { get; }
        public float SpecialLungeSpeed { get; }
        public string SpecialName { get; }
        public string ShieldName { get; }
        public string UltimateName { get; }

        public FighterProfile(
            string id,
            string name,
            string codename,
            string glbRelativePath,
            FighterElement element,
            Color accentColor,
            float walkSpeed,
            float runSpeed,
            float sprintSpeed,
            float acceleration,
            float deceleration,
            float jumpVelocity,
            float dodgeSpeed,
            float dodgeCooldownSec,
            float specialCost,
            float specialCooldownSec,
            float specialLungeSpeed,
            string specialName,
            string shieldName,
            string ultimateName)
        {
            Id = id;
            Name = name;
            Codename = codename;
            GlbRelativePath = glbRelativePath;
            Element = element;
            AccentColor = accentColor;
            WalkSpeed = walkSpeed;
            RunSpeed = runSpeed;
            SprintSpeed = sprintSpeed;
            Acceleration = acceleration;
            Deceleration = deceleration;
            JumpVelocity = jumpVelocity;
            DodgeSpeed = dodgeSpeed;
            DodgeCooldownSec = dodgeCooldownSec;
            SpecialCost = specialCost;
            SpecialCooldownSec = specialCooldownSec;
            SpecialLungeSpeed = specialLungeSpeed;
            SpecialName = specialName;
            ShieldName = shieldName;
            UltimateName = ultimateName;
        }
    }

    /// <summary>
    /// Canonical fighter roster matching GameCatalog.kt and server/src/gameServer.js.
    /// </summary>
    public static class FighterCatalog
    {
        public static readonly FighterProfile[] All =
        {
            new FighterProfile(
                id: "kairo",
                name: "KAIRO",
                codename: "THE FLAME WARRIOR",
                glbRelativePath: "models/kairo_flame_warrior.glb",
                element: FighterElement.Solar,
                accentColor: new Color(0.98f, 0.38f, 0.18f, 1f),
                walkSpeed: 2.65f,
                runSpeed: 5.45f,
                sprintSpeed: 7.55f,
                acceleration: 28f,
                deceleration: 22f,
                jumpVelocity: 8.4f,
                dodgeSpeed: 10.2f,
                dodgeCooldownSec: 0.72f,
                specialCost: 35f,
                specialCooldownSec: 2.8f,
                specialLungeSpeed: 6.4f,
                specialName: "FLAME SURGE",
                shieldName: "EMBER AEGIS",
                ultimateName: "SOLAR CATACLYSM"),
            new FighterProfile(
                id: "ryujin",
                name: "RYUJIN",
                codename: "THE STORM WARRIOR",
                glbRelativePath: "models/ryujin_storm_warrior.glb",
                element: FighterElement.Storm,
                accentColor: new Color(0.24f, 0.80f, 1.0f, 1f),
                walkSpeed: 2.90f,
                runSpeed: 6.05f,
                sprintSpeed: 8.40f,
                acceleration: 34f,
                deceleration: 26f,
                jumpVelocity: 8.9f,
                dodgeSpeed: 11.6f,
                dodgeCooldownSec: 0.52f,
                specialCost: 30f,
                specialCooldownSec: 2.3f,
                specialLungeSpeed: 7.4f,
                specialName: "TEMPEST SLASH",
                shieldName: "CYCLONE BARRIER",
                ultimateName: "RAIJIN OVERDRIVE"),
            new FighterProfile(
                id: "soren",
                name: "SOREN",
                codename: "THE SOVEREIGN VANGUARD",
                glbRelativePath: "models/soren_vanguard.glb",
                element: FighterElement.Frost,
                accentColor: new Color(0.94f, 0.76f, 0.30f, 1f),
                walkSpeed: 2.45f,
                runSpeed: 5.15f,
                sprintSpeed: 6.95f,
                acceleration: 24f,
                deceleration: 20f,
                jumpVelocity: 8.1f,
                dodgeSpeed: 9.5f,
                dodgeCooldownSec: 0.78f,
                specialCost: 35f,
                specialCooldownSec: 3.1f,
                specialLungeSpeed: 4.8f,
                specialName: "SOVEREIGN CLEAVE",
                shieldName: "ROYAL BASTION",
                ultimateName: "ZERO VERDICT")
        };

        public static FighterProfile FindById(string id)
        {
            if (string.IsNullOrWhiteSpace(id)) return All[0];
            foreach (FighterProfile f in All)
            {
                if (string.Equals(f.Id, id, StringComparison.OrdinalIgnoreCase))
                    return f;
            }
            return All[0];
        }

        public static FighterProfile GetNext(string currentId)
        {
            for (int i = 0; i < All.Length; i++)
            {
                if (string.Equals(All[i].Id, currentId, StringComparison.OrdinalIgnoreCase))
                    return All[(i + 1) % All.Length];
            }
            return All[0];
        }
    }
}
