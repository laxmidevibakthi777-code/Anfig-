using System;
using AnimeLegends.Arena;
using AnimeLegends.Audio;
using AnimeLegends.Core;
using AnimeLegends.VFX;
using UnityEngine;

namespace AnimeLegends.Gameplay
{
    public enum MatchPhase
    {
        Countdown,
        Fighting,
        Finished
    }

    public sealed class MatchResultData
    {
        public bool PlayerWon;
        public bool IsDraw;
        public string Reason;
        public float DurationSec;
        public float PlayerHp;
        public float OpponentHp;
        public int MaxCombo;
        public int DamageDealt;
    }

    /// <summary>
    /// Authoritative local match controller for Practice 1v1 duels in 02_Arena:
    /// 3-2-1 countdown, 99s timer, hit/block/dodge detection, combos, KO/TIME UP,
    /// victory/defeat animations, VFX hooks, and rematch state resets.
    /// </summary>
    public sealed class CombatMatchManager : MonoBehaviour
    {
        public const float RoundDurationSec = 99f;

        public MatchPhase Phase { get; private set; } = MatchPhase.Countdown;
        public float CountdownRemaining { get; private set; } = 3.0f;
        public float RoundTimeRemaining { get; private set; } = RoundDurationSec;
        public int ComboCount { get; private set; }
        public int MaxCombo { get; private set; }
        public int TotalDamageDealt { get; private set; }

        public event Action<string, Color> OnCombatCallout;
        public event Action<MatchResultData> OnMatchFinished;

        private LocalFighterController _p1;
        private LocalFighterController _p2;
        private FighterAiInput _ai;
        private ThirdPersonCameraRig _cameraRig;
        private CombatVfxPool _vfxPool;
        private float _elapsedFightSec;
        private float _comboExpireTimer;
        private bool _p1SwingHit;
        private bool _p2SwingHit;

        public void Initialize(
            LocalFighterController p1,
            LocalFighterController p2,
            FighterAiInput ai,
            ThirdPersonCameraRig cameraRig,
            CombatVfxPool vfxPool)
        {
            _p1 = p1;
            _p2 = p2;
            _ai = ai;
            _cameraRig = cameraRig;
            _vfxPool = vfxPool;

            BindVfxEvents(_p1);
            BindVfxEvents(_p2);
            ResetMatch();
        }

        public void ResetMatch()
        {
            Phase = MatchPhase.Countdown;
            CountdownRemaining = 3.0f;
            RoundTimeRemaining = RoundDurationSec;
            _elapsedFightSec = 0f;
            ComboCount = 0;
            MaxCombo = 0;
            TotalDamageDealt = 0;
            _comboExpireTimer = 0f;
            _p1SwingHit = false;
            _p2SwingHit = false;

            _p1?.ResetForMatch(ArenaCollisionWorld.P1SpawnServer, 90f, controlsEnabled: false);
            _p2?.ResetForMatch(ArenaCollisionWorld.P2SpawnServer, -90f, controlsEnabled: false);
            _ai?.SetAiEnabled(false);
            _cameraRig?.SnapToTarget();
        }

        private void BindVfxEvents(LocalFighterController fighter)
        {
            if (fighter == null) return;
            fighter.OnAttackSwing += (pos, yaw, color, isFinish) =>
            {
                _vfxPool?.SpawnSlash(pos, yaw, color, isFinish ? 1.85f : 1.3f);
                CombatSfxPlayer.EnsureInstance().PlaySwing();
                if (fighter == _p1) _p1SwingHit = false;
                else _p2SwingHit = false;
            };
            fighter.OnSpecialTriggered += (pos, yaw, color) =>
            {
                _vfxPool?.SpawnAuraBurst(pos, color, 1.55f);
                _vfxPool?.SpawnImpactRing(pos, color, 3.2f, 0.48f);
                CombatSfxPlayer.EnsureInstance().PlaySpecial();
                if (fighter == _p1) _p1SwingHit = false;
                else _p2SwingHit = false;
            };
            fighter.OnLandImpact += pos =>
            {
                _vfxPool?.SpawnImpactRing(pos, new Color(0.95f, 0.85f, 0.72f, 0.65f), 1.65f, 0.28f);
                CombatSfxPlayer.EnsureInstance().PlayLand();
            };
        }

        private void Update()
        {
            if (_p1 == null || _p2 == null || !_p1.IsLoaded || !_p2.IsLoaded) return;

            if (Phase == MatchPhase.Countdown)
            {
                CountdownRemaining -= Time.deltaTime;
                if (CountdownRemaining <= 0f)
                {
                    Phase = MatchPhase.Fighting;
                    _p1.SetControlsEnabled(true);
                    _p2.SetControlsEnabled(true);
                    _ai?.SetAiEnabled(true);
                    CombatSfxPlayer.EnsureInstance().PlayCountdown();
                    OnCombatCallout?.Invoke("FIGHT!", new Color(0.98f, 0.80f, 0.32f, 1f));
                }
                return;
            }

            if (Phase != MatchPhase.Fighting) return;

            float dt = Mathf.Min(Time.deltaTime, 0.05f);
            _elapsedFightSec += dt;
            RoundTimeRemaining = Mathf.Max(0f, RoundTimeRemaining - dt);

            if (_comboExpireTimer > 0f)
            {
                _comboExpireTimer -= dt;
                if (_comboExpireTimer <= 0f) ComboCount = 0;
            }

            // Evaluate melee & special strikes
            EvaluateStrike(_p1, _p2, ref _p1SwingHit, isPlayerAttacker: true);
            EvaluateStrike(_p2, _p1, ref _p2SwingHit, isPlayerAttacker: false);

            // Check win conditions
            if (_p2.Health <= 0f || _p1.Health <= 0f)
            {
                FinishMatch(
                    playerWon: _p2.Health <= 0f && _p1.Health > 0f,
                    isDraw: _p1.Health <= 0f && _p2.Health <= 0f,
                    reason: "K.O.");
            }
            else if (RoundTimeRemaining <= 0f)
            {
                bool draw = Mathf.Approximately(_p1.Health, _p2.Health);
                FinishMatch(
                    playerWon: _p1.Health > _p2.Health,
                    isDraw: draw,
                    reason: "TIME UP");
            }
        }

        private void EvaluateStrike(
            LocalFighterController attacker,
            LocalFighterController defender,
            ref bool alreadyHit,
            bool isPlayerAttacker)
        {
            if (alreadyHit || (!attacker.IsAttacking && !attacker.IsSpecialActive)) return;

            Vector3 delta = defender.transform.position - attacker.transform.position;
            delta.y = 0f;
            float dist = delta.magnitude;
            float reach = attacker.IsSpecialActive ? 3.25f : 2.35f;
            if (dist > reach) return;

            Vector3 attackerFwd = attacker.transform.forward;
            attackerFwd.y = 0f;
            if (dist > 0.05f && Vector3.Dot(attackerFwd.normalized, delta.normalized) < 0.15f)
                return;

            alreadyHit = true;

            if (defender.IsDodging)
            {
                OnCombatCallout?.Invoke("DODGED!", new Color(0.32f, 0.90f, 0.72f, 1f));
                return;
            }

            float baseDmg = attacker.IsSpecialActive ? 205f : (attacker.ComboStep == 3 ? 140f : 95f);
            bool blocked = defender.IsCurrentlyBlocking;
            float finalDmg = blocked ? baseDmg * 0.15f : baseDmg;

            Vector3 pushDir = dist > 0.05f ? delta.normalized : attackerFwd.normalized;
            defender.ApplyDamage(finalDmg, pushDir, blocked, attacker.IsSpecialActive || attacker.ComboStep == 3);

            Color hitColor = attacker.Profile != null ? attacker.Profile.AccentColor : Color.yellow;
            _vfxPool?.SpawnImpactRing(defender.transform.position, blocked ? Color.cyan : hitColor, blocked ? 1.5f : 2.1f, 0.3f);

            if (blocked)
            {
                CombatSfxPlayer.EnsureInstance().PlayBlock();
                OnCombatCallout?.Invoke($"BLOCKED -{Mathf.RoundToInt(finalDmg)}", new Color(0.45f, 0.78f, 1f, 1f));
                _cameraRig?.TriggerShake(0.05f);
            }
            else
            {
                if (attacker.IsSpecialActive) CombatSfxPlayer.EnsureInstance().PlaySpecial();
                else CombatSfxPlayer.EnsureInstance().PlayHit();
                _cameraRig?.TriggerShake(attacker.IsSpecialActive ? 0.22f : 0.10f);
                if (isPlayerAttacker)
                {
                    ComboCount++;
                    MaxCombo = Mathf.Max(MaxCombo, ComboCount);
                    TotalDamageDealt += Mathf.RoundToInt(finalDmg);
                    _comboExpireTimer = 2.0f;
                    OnCombatCallout?.Invoke(
                        attacker.IsSpecialActive ? $"SPECIAL -{Mathf.RoundToInt(finalDmg)}!" : $"-{Mathf.RoundToInt(finalDmg)}",
                        hitColor);
                }
                else
                {
                    OnCombatCallout?.Invoke($"HIT -{Mathf.RoundToInt(finalDmg)}", new Color(1f, 0.42f, 0.38f, 1f));
                }
            }
        }

        private void FinishMatch(bool playerWon, bool isDraw, string reason)
        {
            Phase = MatchPhase.Finished;
            _p1.SetControlsEnabled(false);
            _p2.SetControlsEnabled(false);
            _ai?.SetAiEnabled(false);

            if (isDraw)
            {
                _p1.PlayMatchEnd(false);
                _p2.PlayMatchEnd(false);
                CombatSfxPlayer.EnsureInstance().PlayDefeat();
            }
            else
            {
                _p1.PlayMatchEnd(playerWon);
                _p2.PlayMatchEnd(!playerWon);
                PlayerSessionState.RecordMatchResult(playerWon);
                if (playerWon) CombatSfxPlayer.EnsureInstance().PlayVictory();
                else CombatSfxPlayer.EnsureInstance().PlayDefeat();
            }

            OnMatchFinished?.Invoke(new MatchResultData
            {
                PlayerWon = playerWon,
                IsDraw = isDraw,
                Reason = reason,
                DurationSec = _elapsedFightSec,
                PlayerHp = Mathf.Max(0f, _p1.Health),
                OpponentHp = Mathf.Max(0f, _p2.Health),
                MaxCombo = MaxCombo,
                DamageDealt = TotalDamageDealt
            });
        }
    }
}
