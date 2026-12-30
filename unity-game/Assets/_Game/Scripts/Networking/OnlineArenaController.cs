using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using AnimeLegends.Arena;
using AnimeLegends.Audio;
using AnimeLegends.Core;
using AnimeLegends.Gameplay;
using AnimeLegends.InputUI;
using AnimeLegends.VFX;
using UnityEngine;

namespace AnimeLegends.Networking
{
    /// <summary>
    /// Coordinates a live online 1v1 or 2v2 match inside 02_Arena.unity:
    /// spawns real 3D GLB RemoteFighterAvatars for all players, streams local touch/keyboard
    /// inputs to the Node.js server at 20 Hz, applies authoritative match_snapshot updates,
    /// triggers hit VFX/callouts, and forwards match_results to the HUD.
    /// </summary>
    public sealed class OnlineArenaController : MonoBehaviour
    {
        private const float InputSendIntervalSec = 0.05f; // 20 Hz

        public RemoteFighterAvatar LocalAvatar { get; private set; }
        public RemoteFighterAvatar PrimaryOpponentAvatar { get; private set; }
        public float RoundTimeRemaining { get; private set; } = 99f;
        public bool IsFinished { get; private set; }
        public bool Is2v2 { get; private set; }

        public string GetTeamStatusSummary()
        {
            if (!Is2v2 || _avatars.Count == 0) return string.Empty;
            float t1Hp = 0f, t1Max = 0f, t2Hp = 0f, t2Max = 0f;
            int t1Alive = 0, t2Alive = 0;
            foreach (RemoteFighterAvatar a in _avatars.Values)
            {
                if (a.Team == 1)
                {
                    t1Hp += a.Health;
                    t1Max += a.MaxHealth;
                    if (a.Health > 0f) t1Alive++;
                }
                else
                {
                    t2Hp += a.Health;
                    t2Max += a.MaxHealth;
                    if (a.Health > 0f) t2Alive++;
                }
            }
            int p1Pct = t1Max > 0f ? Mathf.RoundToInt(100f * t1Hp / t1Max) : 0;
            int p2Pct = t2Max > 0f ? Mathf.RoundToInt(100f * t2Hp / t2Max) : 0;
            return $"BLUE ({t1Alive}) {p1Pct}%   VS   RED ({t2Alive}) {p2Pct}%";
        }

        public event Action<string, Color> OnCombatCallout;
        public event Action<MatchResultData> OnMatchFinished;

        private readonly Dictionary<int, RemoteFighterAvatar> _avatars = new Dictionary<int, RemoteFighterAvatar>();
        private MultiplayerManager _mp;
        private MobileTouchInput _input;
        private ThirdPersonCameraRig _cameraRig;
        private CombatVfxPool _vfxPool;
        private float _inputTimer;
        private int _lastHitEventId = -1;
        private bool _subscribed;

        public async Task InitializeAsync(
            MultiplayerManager mp,
            MobileTouchInput input,
            ThirdPersonCameraRig cameraRig,
            CombatVfxPool vfxPool)
        {
            _mp = mp;
            _input = input;
            _cameraRig = cameraRig;
            _vfxPool = vfxPool;

            PacketEnvelope startPkt = _mp.LastMatchStarted ?? _mp.CurrentRoom;
            Is2v2 = string.Equals(startPkt?.MatchSize, "2V2", StringComparison.OrdinalIgnoreCase);

            RoomPlayerDto[] players = startPkt?.Players;
            if (players == null || players.Length == 0)
            {
                throw new InvalidOperationException("No active online room roster found.");
            }

            foreach (RoomPlayerDto p in players)
            {
                if (p == null) continue;
                var go = new GameObject($"Avatar_Slot{p.Slot}_T{p.Team}");
                go.transform.SetParent(transform, false);
                var avatar = go.AddComponent<RemoteFighterAvatar>();
                await avatar.InitializeAsync(p.Slot, p.Team, p.Callsign, p.FighterId, _vfxPool);
                _avatars[p.Slot] = avatar;

                if (p.Slot == _mp.LocalSlot) LocalAvatar = avatar;
            }

            if (LocalAvatar == null)
            {
                foreach (RemoteFighterAvatar a in _avatars.Values)
                {
                    LocalAvatar = a;
                    break;
                }
            }

            // Pick closest rival on opposing team for the top-right HP bar
            foreach (RemoteFighterAvatar a in _avatars.Values)
            {
                if (LocalAvatar != null && a.Team != LocalAvatar.Team)
                {
                    PrimaryOpponentAvatar = a;
                    break;
                }
            }

            // Apply initial snapshot from match_started if present
            if (_mp.LastMatchStarted?.Snapshot != null)
            {
                ApplySnapshotDto(_mp.LastMatchStarted.Snapshot.RoundTimeSec, _mp.LastMatchStarted.Snapshot.P1,
                    _mp.LastMatchStarted.Snapshot.P2, _mp.LastMatchStarted.Snapshot.Fighters,
                    _mp.LastMatchStarted.Snapshot.LastHitEvent, snapImmediately: true);
            }

            if (_cameraRig != null && LocalAvatar != null)
            {
                _cameraRig.Target = LocalAvatar.transform;
                _cameraRig.SnapToTarget();
            }

            _mp.OnMatchSnapshot += HandleMatchSnapshot;
            _mp.OnMatchResults += HandleMatchResults;
            _subscribed = true;

            OnCombatCallout?.Invoke("ONLINE FIGHT!", new Color(0.98f, 0.80f, 0.32f, 1f));
        }

        private void Update()
        {
            if (IsFinished || _mp == null || _input == null || !_mp.IsAuthenticated) return;

            _inputTimer += Time.deltaTime;
            if (_inputTimer < InputSendIntervalSec) return;
            _inputTimer = 0f;

            Vector2 move = Vector2.ClampMagnitude(_input.MoveAxis, 1f);
            Vector3 worldDir = ComputeCameraRelativeDirection(move);
            Vector3 serverDir = ArenaCollisionWorld.UnityToServer(worldDir);

            bool jump = _input.ConsumeJump();
            bool attack = _input.ConsumeAttack();
            bool special = _input.ConsumeSpecial();
            bool dodge = _input.ConsumeDodge();
            string action = special ? "SPECIAL" : (attack ? "ATTACK" : "NONE");

            _ = _mp.SendCombatInputAsync(
                serverDir.x * move.magnitude,
                serverDir.z * move.magnitude,
                _input.IsBlocking,
                action,
                jump,
                dodge,
                shield: false);
        }

        private Vector3 ComputeCameraRelativeDirection(Vector2 moveAxis)
        {
            if (moveAxis.sqrMagnitude < 0.002f) return Vector3.zero;
            Vector3 camForward = _cameraRig != null
                ? Vector3.ProjectOnPlane(_cameraRig.transform.forward, Vector3.up).normalized
                : Vector3.forward;
            Vector3 camRight = _cameraRig != null
                ? Vector3.ProjectOnPlane(_cameraRig.transform.right, Vector3.up).normalized
                : Vector3.right;
            return (camForward * moveAxis.y + camRight * moveAxis.x).normalized;
        }

        private void HandleMatchSnapshot(PacketEnvelope pkt)
        {
            if (pkt == null) return;
            ApplySnapshotDto(pkt.RoundTimeSec, pkt.P1, pkt.P2, pkt.Fighters, pkt.LastHitEvent, snapImmediately: false);
        }

        private void ApplySnapshotDto(
            int roundTimeSec,
            FighterSnapshotDto p1,
            FighterSnapshotDto p2,
            FighterSnapshotDto[] fighters,
            HitEventDto hitEvent,
            bool snapImmediately)
        {
            if (roundTimeSec >= 0) RoundTimeRemaining = roundTimeSec;

            if (fighters != null && fighters.Length > 0)
            {
                foreach (FighterSnapshotDto dto in fighters)
                {
                    if (dto != null && _avatars.TryGetValue(dto.Slot, out RemoteFighterAvatar avatar))
                    {
                        avatar.ApplySnapshot(dto, snapImmediately);
                    }
                }
            }
            else
            {
                if (p1 != null && _avatars.TryGetValue(p1.Slot > 0 ? p1.Slot : 1, out RemoteFighterAvatar a1))
                    a1.ApplySnapshot(p1, snapImmediately);
                if (p2 != null && _avatars.TryGetValue(p2.Slot > 0 ? p2.Slot : 2, out RemoteFighterAvatar a2))
                    a2.ApplySnapshot(p2, snapImmediately);
            }

            if (hitEvent != null && hitEvent.Id > _lastHitEventId)
            {
                _lastHitEventId = hitEvent.Id;
                HandleHitFeedback(hitEvent);
            }
        }

        private void HandleHitFeedback(HitEventDto hit)
        {
            if (_avatars.TryGetValue(hit.DefenderSlot, out RemoteFighterAvatar def))
            {
                bool blocked = hit.Type == "BLOCKED" || hit.Type == "SHIELD_BLOCK";
                bool dodged = hit.Type == "DODGED";
                if (!dodged)
                {
                    Color c = blocked ? Color.cyan : (hit.Type == "SPECIAL" ? new Color(0.98f, 0.72f, 0.24f, 1f) : new Color(1f, 0.35f, 0.30f, 1f));
                    _vfxPool?.SpawnImpactRing(def.transform.position, c, blocked ? 1.5f : 2.1f, 0.3f);
                    _cameraRig?.TriggerShake(hit.Type == "SPECIAL" ? 0.20f : (blocked ? 0.05f : 0.10f));
                    if (blocked) CombatSfxPlayer.EnsureInstance().PlayBlock();
                    else if (hit.Type == "SPECIAL") CombatSfxPlayer.EnsureInstance().PlaySpecial();
                    else CombatSfxPlayer.EnsureInstance().PlayHit();
                }

                string label = dodged ? "DODGED!" : (blocked ? $"BLOCKED -{Mathf.RoundToInt(hit.Damage)}" : $"-{Mathf.RoundToInt(hit.Damage)}");
                OnCombatCallout?.Invoke(label, dodged ? new Color(0.32f, 0.90f, 0.72f, 1f) : (blocked ? Color.cyan : new Color(1f, 0.48f, 0.36f, 1f)));
            }
        }

        private void HandleMatchResults(PacketEnvelope pkt)
        {
            if (IsFinished || pkt == null) return;
            IsFinished = true;

            int myTeam = LocalAvatar != null ? LocalAvatar.Team : _mp.LocalTeam;
            bool isDraw = pkt.WinnerTeam == 0 && pkt.WinnerSlot == 0;
            bool won = !isDraw && (Is2v2
                ? pkt.WinnerTeam == myTeam
                : pkt.WinnerSlot == _mp.LocalSlot);

            foreach (RemoteFighterAvatar avatar in _avatars.Values)
            {
                bool avatarWon = !isDraw && (Is2v2 ? avatar.Team == pkt.WinnerTeam : avatar.Slot == pkt.WinnerSlot);
                avatar.PlayMatchEnd(avatarWon);
            }

            if (!isDraw) PlayerSessionState.RecordMatchResult(won);
            if (won) CombatSfxPlayer.EnsureInstance().PlayVictory();
            else CombatSfxPlayer.EnsureInstance().PlayDefeat();

            OnMatchFinished?.Invoke(new MatchResultData
            {
                PlayerWon = won,
                IsDraw = isDraw,
                Reason = string.IsNullOrEmpty(pkt.Reason) ? "MATCH END" : pkt.Reason.Replace('_', ' '),
                DurationSec = pkt.DurationSec,
                PlayerHp = LocalAvatar != null ? LocalAvatar.Health : 0f,
                OpponentHp = PrimaryOpponentAvatar != null ? PrimaryOpponentAvatar.Health : 0f,
                MaxCombo = LocalAvatar != null ? LocalAvatar.MaxCombo : 0,
                DamageDealt = 0
            });
        }

        private void OnDestroy()
        {
            if (_subscribed && _mp != null)
            {
                _mp.OnMatchSnapshot -= HandleMatchSnapshot;
                _mp.OnMatchResults -= HandleMatchResults;
            }
        }
    }
}
