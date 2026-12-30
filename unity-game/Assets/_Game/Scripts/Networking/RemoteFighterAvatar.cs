using System;
using System.Threading.Tasks;
using AnimeLegends.Arena;
using AnimeLegends.Characters;
using AnimeLegends.Core;
using AnimeLegends.VFX;
using GLTFast;
using UnityEngine;
using UnityEngine.Rendering;

namespace AnimeLegends.Networking
{
    /// <summary>
    /// Interpolated 3D GLB fighter avatar driven solely by authoritative server
    /// snapshots in Online 1v1 and 2v2 matches. Converts server right-handed coordinates
    /// to Unity left-handed coordinates matching glTFast output.
    /// </summary>
    public sealed class RemoteFighterAvatar : MonoBehaviour
    {
        public int Slot { get; private set; }
        public int Team { get; private set; }
        public string Callsign { get; private set; } = "FIGHTER";
        public FighterProfile Profile { get; private set; }
        public ArenaZone CurrentZone { get; private set; } = ArenaZone.CentralPlaza;
        public float Health { get; private set; } = 1000f;
        public float MaxHealth { get; private set; } = 1000f;
        public float Energy { get; private set; } = 100f;
        public float MaxEnergy => 100f;
        public int ComboCount { get; private set; }
        public int MaxCombo { get; private set; }
        public string ActiveStateLabel { get; private set; } = "IDLE";
        public bool IsLoaded { get; private set; }

        private GltfImport _gltf;
        private GameObject _modelInstance;
        private GameObject _shieldBubble;
        private GltfAnimationPlayer _animPlayer;
        private CombatVfxPool _vfxPool;

        private Vector3 _targetUnityPos;
        private float _targetUnityYaw;
        private bool _hasSnapshot;
        private string _lastAnimState;

        public async Task InitializeAsync(
            int slot,
            int team,
            string callsign,
            string fighterId,
            CombatVfxPool vfxPool)
        {
            Slot = slot;
            Team = team > 0 ? team : (slot <= 2 ? 1 : 2);
            Callsign = string.IsNullOrWhiteSpace(callsign) ? $"PLAYER {slot}" : callsign;
            _vfxPool = vfxPool;
            Profile = FighterCatalog.FindById(fighterId);

            byte[] glbBytes = await StreamingAssetLoader.LoadBytesAsync(Profile.GlbRelativePath);
            var gltf = new GltfImport();
            bool ok = await gltf.LoadGltfBinary(
                glbBytes,
                new Uri(StreamingAssetLoader.BuildUri(Profile.GlbRelativePath)));
            if (!ok)
            {
                gltf.Dispose();
                throw new InvalidOperationException($"glTFast failed to load {Profile.GlbRelativePath}");
            }

            _gltf = gltf;
            _modelInstance = new GameObject($"OnlineFighter_{Slot}_{Profile.Id}");
            _modelInstance.transform.SetParent(transform, false);
            bool inst = await _gltf.InstantiateMainSceneAsync(_modelInstance.transform);
            if (!inst)
            {
                throw new InvalidOperationException($"glTFast failed to instantiate {Profile.Id}");
            }

            foreach (Renderer r in _modelInstance.GetComponentsInChildren<Renderer>(true))
            {
                r.shadowCastingMode = ShadowCastingMode.On;
                r.receiveShadows = true;
            }

            if (_vfxPool != null)
            {
                Color tint = new Color(Profile.AccentColor.r, Profile.AccentColor.g, Profile.AccentColor.b, 0.35f);
                _shieldBubble = _vfxPool.AttachShieldInstance(transform, tint);
            }

            _animPlayer = new GltfAnimationPlayer(_modelInstance);
            _animPlayer.Play("idle", 0.05f, 1.0f, true);
            IsLoaded = true;
        }

        public void ApplySnapshot(FighterSnapshotDto dto, bool snapImmediately = false)
        {
            if (dto == null) return;

            Health = Mathf.Max(0f, dto.Hp);
            MaxHealth = dto.MaxHp > 1f ? dto.MaxHp : 1000f;
            Energy = Mathf.Clamp(dto.Energy, 0f, MaxEnergy);
            ComboCount = dto.ComboCount;
            MaxCombo = Mathf.Max(MaxCombo, dto.MaxCombo);
            ActiveStateLabel = string.IsNullOrEmpty(dto.State) ? "IDLE" : dto.State;

            Vector3 serverPos = new Vector3(dto.X, dto.Y, dto.Z);
            _targetUnityPos = ArenaCollisionWorld.ServerToUnity(serverPos);
            _targetUnityYaw = ArenaCollisionWorld.ServerYawToUnityYaw(dto.YawDeg);
            CurrentZone = ArenaCollisionWorld.ZoneAtServer(dto.X, dto.Z);

            if (!_hasSnapshot || snapImmediately)
            {
                transform.position = _targetUnityPos;
                transform.rotation = Quaternion.Euler(0f, _targetUnityYaw, 0f);
                _hasSnapshot = true;
            }

            if (_shieldBubble != null)
            {
                _shieldBubble.SetActive(dto.ShieldActive || string.Equals(dto.AnimState, "DEFEND", StringComparison.OrdinalIgnoreCase));
            }

            string animKey = MapServerAnimToClip(dto.AnimState);
            if (!string.Equals(animKey, _lastAnimState, StringComparison.OrdinalIgnoreCase))
            {
                _lastAnimState = animKey;
                bool isAttackOrSpecial = animKey == "punch" || animKey == "special" || animKey == "hit_react" || animKey == "dodge";
                _animPlayer?.Play(animKey, isAttackOrSpecial ? 0.07f : 0.12f, animKey == "punch" ? 1.2f : 1.0f, isAttackOrSpecial);

                if (Profile != null && _vfxPool != null)
                {
                    if (animKey == "punch")
                        _vfxPool.SpawnSlash(_targetUnityPos, _targetUnityYaw, Profile.AccentColor, dto.ComboStep >= 3 ? 1.8f : 1.3f);
                    else if (animKey == "special")
                    {
                        _vfxPool.SpawnAuraBurst(_targetUnityPos, Profile.AccentColor, 1.55f);
                        _vfxPool.SpawnImpactRing(_targetUnityPos, Profile.AccentColor, 3.2f, 0.48f);
                    }
                }
            }
        }

        public void PlayMatchEnd(bool victory)
        {
            _lastAnimState = victory ? "victory" : "defeat";
            ActiveStateLabel = victory ? "VICTORY" : "DEFEAT";
            if (_shieldBubble != null) _shieldBubble.SetActive(false);
            _animPlayer?.Play(_lastAnimState, 0.12f, 1.0f, true);
        }

        private void Update()
        {
            if (!_hasSnapshot) return;
            float blend = 1f - Mathf.Exp(-14f * Time.deltaTime);
            transform.position = Vector3.Lerp(transform.position, _targetUnityPos, blend);
            float yaw = Mathf.LerpAngle(transform.eulerAngles.y, _targetUnityYaw, blend);
            transform.rotation = Quaternion.Euler(0f, yaw, 0f);
        }

        private static string MapServerAnimToClip(string serverAnim)
        {
            if (string.IsNullOrEmpty(serverAnim)) return "idle";
            switch (serverAnim.ToUpperInvariant())
            {
                case "WALK": return "walk";
                case "RUN":
                case "SPRINT": return "run";
                case "JUMP":
                case "FALL": return "jump";
                case "LAND": return "landing";
                case "ATTACK": return "punch";
                case "SPECIAL_ATTACK": return "special";
                case "DEFEND": return "block";
                case "DODGE": return "dodge";
                case "HIT_REACTION":
                case "RECOVERY": return "hit_react";
                case "VICTORY": return "victory";
                case "DEFEAT": return "defeat";
                default: return "idle";
            }
        }

        private void OnDestroy()
        {
            _gltf?.Dispose();
            _gltf = null;
        }
    }
}
