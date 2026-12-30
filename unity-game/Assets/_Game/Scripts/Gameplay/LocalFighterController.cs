using System;
using System.Threading.Tasks;
using AnimeLegends.Arena;
using AnimeLegends.Characters;
using AnimeLegends.Core;
using AnimeLegends.VFX;
using GLTFast;
using UnityEngine;
using UnityEngine.Rendering;

namespace AnimeLegends.Gameplay
{
    public interface IFighterInputSource
    {
        Vector2 MoveAxis { get; }
        bool IsBlocking { get; }
        bool ConsumeJump();
        bool ConsumeAttack();
        bool ConsumeSpecial();
        bool ConsumeDodge();
    }

    /// <summary>
    /// Reusable third-person anime fighter controller driven by either touch/keyboard
    /// input (player) or FighterAiInput (sparring opponent) inside Sakura Sky Citadel.
    /// </summary>
    public sealed class LocalFighterController : MonoBehaviour
    {
        public FighterProfile Profile { get; private set; }
        public ArenaZone CurrentZone { get; private set; } = ArenaZone.CentralPlaza;
        public float Energy { get; private set; } = 100f;
        public float MaxEnergy => 100f;
        public float Health { get; private set; } = 1000f;
        public float MaxHealth => 1000f;
        public string ActiveStateLabel { get; private set; } = "IDLE";
        public bool IsLoaded { get; private set; }
        public bool UseWorldSpaceInput { get; set; }

        public bool IsAttacking => _actionTimer > 0f && (_activeActionClip == "punch" || _activeActionClip == "kick");
        public bool IsSpecialActive => _actionTimer > 0f && _activeActionClip == "special";
        public bool IsDodging => _actionTimer > 0f && _activeActionClip == "dodge";
        public bool IsCurrentlyBlocking { get; private set; }
        public int ComboStep => _comboStep;

        public event Action<FighterProfile> OnFighterLoaded;
        public event Action<Vector3, float, Color, bool> OnAttackSwing;
        public event Action<Vector3, float, Color> OnSpecialTriggered;
        public event Action<Vector3> OnLandImpact;

        private IFighterInputSource _input;
        private ThirdPersonCameraRig _cameraRig;
        private CombatVfxPool _vfxPool;
        private GltfImport _gltf;
        private GameObject _modelInstance;
        private GameObject _shieldBubble;
        private GltfAnimationPlayer _animPlayer;

        private Vector3 _serverPos;
        private float _verticalVelocity;
        private bool _isGrounded = true;
        private float _unityYaw;
        private float _horizontalSpeed;
        private float _actionTimer;
        private float _dodgeCooldown;
        private float _specialCooldown;
        private float _landRecoverTimer;
        private int _comboStep;
        private float _comboResetTimer;
        private Vector3 _serverActionVel;
        private string _activeActionClip;
        private bool _isLoading;
        private bool _controlsEnabled = true;
        private bool _matchEnded;

        public void Initialize(
            IFighterInputSource input,
            ThirdPersonCameraRig cameraRig,
            CombatVfxPool vfxPool,
            Vector2 spawnServer,
            float serverYawDeg)
        {
            _input = input;
            _cameraRig = cameraRig;
            _vfxPool = vfxPool;

            _serverPos = new Vector3(
                spawnServer.x,
                ArenaCollisionWorld.SampleGroundHeightServer(spawnServer.x, spawnServer.y),
                spawnServer.y);
            _unityYaw = ArenaCollisionWorld.ServerYawToUnityYaw(serverYawDeg);
            SyncTransform();
        }

        public void SetControlsEnabled(bool enabled)
        {
            _controlsEnabled = enabled;
            if (!enabled)
            {
                _horizontalSpeed = 0f;
                IsCurrentlyBlocking = false;
                if (_shieldBubble != null) _shieldBubble.SetActive(false);
            }
        }

        public void ResetForMatch(Vector2 spawnServer, float serverYawDeg, bool controlsEnabled)
        {
            Health = MaxHealth;
            Energy = MaxEnergy;
            _serverPos = new Vector3(
                spawnServer.x,
                ArenaCollisionWorld.SampleGroundHeightServer(spawnServer.x, spawnServer.y),
                spawnServer.y);
            _unityYaw = ArenaCollisionWorld.ServerYawToUnityYaw(serverYawDeg);
            _verticalVelocity = 0f;
            _isGrounded = true;
            _horizontalSpeed = 0f;
            _actionTimer = 0f;
            _dodgeCooldown = 0f;
            _specialCooldown = 0f;
            _landRecoverTimer = 0f;
            _comboStep = 0;
            _comboResetTimer = 0f;
            _serverActionVel = Vector3.zero;
            _activeActionClip = null;
            _matchEnded = false;
            IsCurrentlyBlocking = false;
            _controlsEnabled = controlsEnabled;
            ActiveStateLabel = "IDLE";
            if (_shieldBubble != null) _shieldBubble.SetActive(false);
            SyncTransform();
            _animPlayer?.Play("idle", 0.08f, 1.0f, true);
        }

        public void ApplyDamage(float amount, Vector3 pushDirUnity, bool blocked, bool knockback)
        {
            if (_matchEnded) return;
            Health = Mathf.Max(0f, Health - amount);

            Vector3 pushServer = ArenaCollisionWorld.UnityToServer(pushDirUnity);
            _serverActionVel = pushServer * (blocked ? 2.2f : (knockback ? 6.8f : 3.2f));
            _activeActionClip = "hit_react";
            _actionTimer = blocked ? 0.14f : (knockback ? 0.44f : 0.24f);
            ActiveStateLabel = blocked ? "GUARD HIT" : (knockback ? "KNOCKBACK" : "HIT");

            if (!blocked)
            {
                _animPlayer?.Play(knockback ? "knockback" : "hit_react", 0.05f, 1.0f, true);
            }
        }

        public void PlayMatchEnd(bool victory)
        {
            _matchEnded = true;
            _controlsEnabled = false;
            _actionTimer = 0f;
            _serverActionVel = Vector3.zero;
            IsCurrentlyBlocking = false;
            if (_shieldBubble != null) _shieldBubble.SetActive(false);
            ActiveStateLabel = victory ? "VICTORY" : "DEFEAT";
            _animPlayer?.Play(victory ? "victory" : "defeat", 0.12f, 1.0f, true);
        }

        public async Task LoadFighterAsync(string fighterId)
        {
            if (_isLoading) return;
            _isLoading = true;
            IsLoaded = false;

            try
            {
                FighterProfile targetProfile = FighterCatalog.FindById(fighterId);
                byte[] glbBytes = await StreamingAssetLoader.LoadBytesAsync(targetProfile.GlbRelativePath);

                var nextGltf = new GltfImport();
                bool ok = await nextGltf.LoadGltfBinary(
                    glbBytes,
                    new Uri(StreamingAssetLoader.BuildUri(targetProfile.GlbRelativePath)));
                if (!ok)
                {
                    nextGltf.Dispose();
                    throw new InvalidOperationException($"glTFast failed to parse {targetProfile.GlbRelativePath}");
                }

                if (_modelInstance != null)
                {
                    Destroy(_modelInstance);
                    _modelInstance = null;
                }
                _gltf?.Dispose();
                _gltf = nextGltf;

                _modelInstance = new GameObject($"Fighter_{targetProfile.Id}");
                _modelInstance.transform.SetParent(transform, false);
                bool instantiated = await _gltf.InstantiateMainSceneAsync(_modelInstance.transform);
                if (!instantiated)
                {
                    throw new InvalidOperationException($"glTFast failed to instantiate {targetProfile.Id}");
                }

                foreach (Renderer r in _modelInstance.GetComponentsInChildren<Renderer>(true))
                {
                    r.shadowCastingMode = ShadowCastingMode.On;
                    r.receiveShadows = true;
                }

                if (_shieldBubble != null) Destroy(_shieldBubble);
                _shieldBubble = _vfxPool != null
                    ? _vfxPool.AttachShieldInstance(transform, new Color(targetProfile.AccentColor.r, targetProfile.AccentColor.g, targetProfile.AccentColor.b, 0.35f))
                    : null;

                Profile = targetProfile;
                _animPlayer = new GltfAnimationPlayer(_modelInstance);
                _animPlayer.Play("idle", 0.05f, 1.0f, true);
                IsLoaded = true;
                OnFighterLoaded?.Invoke(Profile);
            }
            catch (Exception ex)
            {
                Debug.LogError($"[LocalFighterController] Fighter load failed: {ex}");
            }
            finally
            {
                _isLoading = false;
            }
        }

        private void Update()
        {
            if (!IsLoaded || Profile == null || _matchEnded) return;

            float dt = Mathf.Min(Time.deltaTime, 0.05f);
            _dodgeCooldown = Mathf.Max(0f, _dodgeCooldown - dt);
            _specialCooldown = Mathf.Max(0f, _specialCooldown - dt);
            _landRecoverTimer = Mathf.Max(0f, _landRecoverTimer - dt);
            _comboResetTimer = Mathf.Max(0f, _comboResetTimer - dt);
            if (_comboResetTimer <= 0f) _comboStep = 0;

            Energy = Mathf.Min(MaxEnergy, Energy + dt * 9.5f);

            Vector2 moveInput = (_controlsEnabled && _input != null) ? Vector2.ClampMagnitude(_input.MoveAxis, 1f) : Vector2.zero;
            bool blocking = _controlsEnabled && _input != null && _input.IsBlocking && _isGrounded && _actionTimer <= 0f;
            IsCurrentlyBlocking = blocking;
            if (_shieldBubble != null) _shieldBubble.SetActive(blocking);

            if (_actionTimer > 0f)
            {
                _actionTimer = Mathf.Max(0f, _actionTimer - dt);
                if (_serverActionVel.sqrMagnitude > 0.01f)
                {
                    ApplyServerHorizontalMove(_serverActionVel.x * dt, _serverActionVel.z * dt);
                    _serverActionVel = Vector3.Lerp(_serverActionVel, Vector3.zero, dt * 6f);
                }
            }
            else if (_controlsEnabled && _input != null)
            {
                if (_input.ConsumeDodge() && _dodgeCooldown <= 0f) StartDodge(moveInput);
                else if (_input.ConsumeSpecial() && _specialCooldown <= 0f && Energy >= Profile.SpecialCost) StartSpecial();
                else if (_input.ConsumeAttack()) StartAttack();
                else if (_input.ConsumeJump() && _isGrounded)
                {
                    _verticalVelocity = Profile.JumpVelocity;
                    _isGrounded = false;
                    ActiveStateLabel = "JUMP";
                    _animPlayer?.Play("jump", 0.08f, 1.0f, true);
                }
            }

            if (_actionTimer <= 0f && !blocking)
            {
                float mag = moveInput.magnitude;
                if (mag > 0.06f)
                {
                    Vector3 worldDir = ComputeWorldMoveDir(moveInput);
                    float targetSpeed = mag > 0.88f
                        ? Profile.SprintSpeed
                        : (mag > 0.42f ? Profile.RunSpeed : Profile.WalkSpeed);

                    _horizontalSpeed = Mathf.MoveTowards(_horizontalSpeed, targetSpeed * mag, Profile.Acceleration * dt);

                    Vector3 serverDir = ArenaCollisionWorld.UnityToServer(worldDir);
                    ApplyServerHorizontalMove(serverDir.x * _horizontalSpeed * dt, serverDir.z * _horizontalSpeed * dt);

                    float targetUnityYaw = Mathf.Atan2(worldDir.x, worldDir.z) * Mathf.Rad2Deg;
                    _unityYaw = Mathf.MoveTowardsAngle(_unityYaw, targetUnityYaw, 620f * dt);
                }
                else
                {
                    _horizontalSpeed = Mathf.MoveTowards(_horizontalSpeed, 0f, Profile.Deceleration * dt);
                }
            }
            else if (blocking)
            {
                _horizontalSpeed = Mathf.MoveTowards(_horizontalSpeed, 0f, Profile.Deceleration * 1.4f * dt);
            }

            float groundY = ArenaCollisionWorld.SampleGroundHeightServer(_serverPos.x, _serverPos.z);
            if (!_isGrounded || _serverPos.y > groundY + 0.03f)
            {
                _verticalVelocity -= ArenaCollisionWorld.Gravity * dt;
                _serverPos.y += _verticalVelocity * dt;
                if (_serverPos.y <= groundY)
                {
                    _serverPos.y = groundY;
                    _verticalVelocity = 0f;
                    _isGrounded = true;
                    _landRecoverTimer = 0.22f;
                    _animPlayer?.Play("landing", 0.07f, 1.15f, true);
                    OnLandImpact?.Invoke(ArenaCollisionWorld.ServerToUnity(_serverPos));
                }
            }
            else
            {
                _serverPos.y = groundY;
            }

            CurrentZone = ArenaCollisionWorld.ZoneAtServer(_serverPos.x, _serverPos.z);
            SyncTransform();
            UpdateLocomotionAnimation(blocking);
        }

        private Vector3 ComputeWorldMoveDir(Vector2 moveInput)
        {
            if (UseWorldSpaceInput)
            {
                return new Vector3(moveInput.x, 0f, moveInput.y).normalized;
            }
            Vector3 camForward = _cameraRig != null
                ? Vector3.ProjectOnPlane(_cameraRig.transform.forward, Vector3.up).normalized
                : Vector3.forward;
            Vector3 camRight = _cameraRig != null
                ? Vector3.ProjectOnPlane(_cameraRig.transform.right, Vector3.up).normalized
                : Vector3.right;
            return (camForward * moveInput.y + camRight * moveInput.x).normalized;
        }

        private void StartAttack()
        {
            _comboStep = (_comboStep % 3) + 1;
            _comboResetTimer = 1.25f;
            _actionTimer = _comboStep == 3 ? 0.52f : 0.34f;
            _activeActionClip = _comboStep == 2 ? "kick" : "punch";
            ActiveStateLabel = _comboStep == 3 ? "COMBO FINISH" : (_comboStep == 2 ? "KICK" : "ATTACK");
            Vector3 fwdUnity = Quaternion.Euler(0f, _unityYaw, 0f) * Vector3.forward;
            _serverActionVel = ArenaCollisionWorld.UnityToServer(fwdUnity) * (_comboStep == 3 ? 4.2f : 2.1f);
            _animPlayer?.Play(_activeActionClip, 0.07f, 1.2f, true);
            OnAttackSwing?.Invoke(transform.position, _unityYaw, Profile.AccentColor, _comboStep == 3);
        }

        private void StartSpecial()
        {
            Energy = Mathf.Max(0f, Energy - Profile.SpecialCost);
            _specialCooldown = Profile.SpecialCooldownSec;
            _actionTimer = 0.68f;
            _activeActionClip = "special";
            ActiveStateLabel = Profile.SpecialName;
            Vector3 fwdUnity = Quaternion.Euler(0f, _unityYaw, 0f) * Vector3.forward;
            _serverActionVel = ArenaCollisionWorld.UnityToServer(fwdUnity) * Profile.SpecialLungeSpeed;
            _animPlayer?.Play("special", 0.08f, 1.0f, true);
            OnSpecialTriggered?.Invoke(transform.position, _unityYaw, Profile.AccentColor);
        }

        private void StartDodge(Vector2 moveInput)
        {
            _dodgeCooldown = Profile.DodgeCooldownSec;
            _actionTimer = 0.32f;
            _activeActionClip = "dodge";
            ActiveStateLabel = "DODGE";

            Vector3 dirUnity = moveInput.sqrMagnitude > 0.08f
                ? ComputeWorldMoveDir(moveInput)
                : Quaternion.Euler(0f, _unityYaw, 0f) * Vector3.forward;

            _unityYaw = Mathf.Atan2(dirUnity.x, dirUnity.z) * Mathf.Rad2Deg;
            _serverActionVel = ArenaCollisionWorld.UnityToServer(dirUnity) * Profile.DodgeSpeed;
            _animPlayer?.Play("dodge", 0.06f, 1.15f, true);
        }

        private void ApplyServerHorizontalMove(float dx, float dz)
        {
            Vector2 resolved = ArenaCollisionWorld.ResolvePositionServer(
                _serverPos.x + dx,
                _serverPos.z + dz,
                _serverPos.x,
                _serverPos.z);
            _serverPos.x = resolved.x;
            _serverPos.z = resolved.y;
        }

        private void SyncTransform()
        {
            transform.position = ArenaCollisionWorld.ServerToUnity(_serverPos);
            transform.rotation = Quaternion.Euler(0f, _unityYaw, 0f);
        }

        private void UpdateLocomotionAnimation(bool blocking)
        {
            if (_actionTimer > 0f || _landRecoverTimer > 0f) return;

            if (!_isGrounded)
            {
                ActiveStateLabel = _verticalVelocity >= 0f ? "JUMP" : "FALL";
                _animPlayer?.Play("jump", 0.12f, 1.0f);
                return;
            }
            if (blocking)
            {
                ActiveStateLabel = "BLOCK";
                _animPlayer?.Play("block", 0.10f, 1.0f);
                return;
            }
            if (_horizontalSpeed >= Profile.RunSpeed * 1.08f)
            {
                ActiveStateLabel = "SPRINT";
                _animPlayer?.Play("run", 0.12f, 1.28f);
            }
            else if (_horizontalSpeed >= Profile.WalkSpeed * 1.12f)
            {
                ActiveStateLabel = "RUN";
                _animPlayer?.Play("run", 0.12f, 1.0f);
            }
            else if (_horizontalSpeed >= 0.35f)
            {
                ActiveStateLabel = "WALK";
                _animPlayer?.Play("walk", 0.14f, 1.0f);
            }
            else
            {
                ActiveStateLabel = "IDLE";
                _animPlayer?.Play("idle", 0.16f, 1.0f);
            }
        }

        private void OnDestroy()
        {
            _gltf?.Dispose();
            _gltf = null;
        }
    }
}
