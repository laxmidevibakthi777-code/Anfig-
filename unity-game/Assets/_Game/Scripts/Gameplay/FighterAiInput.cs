using AnimeLegends.Gameplay;
using UnityEngine;

namespace AnimeLegends.Gameplay
{
    /// <summary>
    /// State-based sparring AI controller implementing IFighterInputSource so the
    /// exact same LocalFighterController drives both the player and AI opponent.
    /// </summary>
    public sealed class FighterAiInput : MonoBehaviour, IFighterInputSource
    {
        private enum AiState
        {
            Approach,
            Strafe,
            Attack,
            Guard,
            Retreat
        }

        public Vector2 MoveAxis { get; private set; }
        public bool IsBlocking { get; private set; }

        private LocalFighterController _self;
        private LocalFighterController _target;
        private AiState _state = AiState.Approach;
        private float _decisionTimer;
        private float _strafeSign = 1f;
        private bool _jumpQueued;
        private bool _attackQueued;
        private bool _specialQueued;
        private bool _dodgeQueued;
        private bool _enabled;

        public void Bind(LocalFighterController self, LocalFighterController target)
        {
            _self = self;
            _target = target;
            _enabled = true;
            _decisionTimer = 0.25f;
        }

        public void SetAiEnabled(bool enabled)
        {
            _enabled = enabled;
            if (!enabled)
            {
                MoveAxis = Vector2.zero;
                IsBlocking = false;
            }
        }

        public bool ConsumeJump() => Consume(ref _jumpQueued);
        public bool ConsumeAttack() => Consume(ref _attackQueued);
        public bool ConsumeSpecial() => Consume(ref _specialQueued);
        public bool ConsumeDodge() => Consume(ref _dodgeQueued);

        private static bool Consume(ref bool flag)
        {
            if (!flag) return false;
            flag = false;
            return true;
        }

        private void Update()
        {
            if (!_enabled || _self == null || _target == null || !_self.IsLoaded || !_target.IsLoaded)
            {
                MoveAxis = Vector2.zero;
                IsBlocking = false;
                return;
            }

            Vector3 toTarget = _target.transform.position - _self.transform.position;
            toTarget.y = 0f;
            float dist = toTarget.magnitude;

            _decisionTimer -= Time.deltaTime;
            if (_decisionTimer <= 0f)
            {
                ChooseNextState(dist);
            }

            IsBlocking = false;
            Vector2 move = Vector2.zero;

            // World-relative steering passed as raw X/Z (camera-independent when UseWorldDirection = true)
            Vector3 dir = dist > 0.05f ? toTarget / dist : Vector3.forward;
            Vector3 right = new Vector3(dir.z, 0f, -dir.x);

            switch (_state)
            {
                case AiState.Approach:
                    move = new Vector2(dir.x, dir.z) * (dist > 5.0f ? 0.95f : 0.72f);
                    break;
                case AiState.Strafe:
                    move = new Vector2(right.x * _strafeSign + dir.x * 0.25f, right.z * _strafeSign + dir.z * 0.25f);
                    break;
                case AiState.Attack:
                    move = new Vector2(dir.x, dir.z) * 0.35f;
                    break;
                case AiState.Guard:
                    IsBlocking = true;
                    break;
                case AiState.Retreat:
                    move = new Vector2(-dir.x, -dir.z) * 0.75f;
                    break;
            }

            MoveAxis = Vector2.ClampMagnitude(move, 1f);
        }

        private void ChooseNextState(float dist)
        {
            bool targetThreatening = _target.IsAttacking || _target.IsSpecialActive;

            if (targetThreatening && dist < 3.4f)
            {
                float r = Random.value;
                if (r < 0.45f)
                {
                    _state = AiState.Guard;
                    _decisionTimer = Random.Range(0.45f, 0.75f);
                    return;
                }
                if (r < 0.75f)
                {
                    _dodgeQueued = true;
                    _state = AiState.Retreat;
                    _decisionTimer = Random.Range(0.35f, 0.55f);
                    return;
                }
            }

            if (dist > 3.0f)
            {
                _state = Random.value < 0.78f ? AiState.Approach : AiState.Strafe;
                _strafeSign = Random.value < 0.5f ? -1f : 1f;
                _decisionTimer = Random.Range(0.55f, 1.05f);
                if (Random.value < 0.12f) _jumpQueued = true;
            }
            else
            {
                float roll = Random.value;
                if (roll < 0.22f && _self.Energy >= 35f)
                {
                    _specialQueued = true;
                    _state = AiState.Attack;
                    _decisionTimer = 0.78f;
                }
                else if (roll < 0.68f)
                {
                    _attackQueued = true;
                    _state = AiState.Attack;
                    _decisionTimer = Random.Range(0.42f, 0.68f);
                }
                else if (roll < 0.85f)
                {
                    _state = AiState.Strafe;
                    _strafeSign = Random.value < 0.5f ? -1f : 1f;
                    _decisionTimer = Random.Range(0.45f, 0.80f);
                }
                else
                {
                    _state = AiState.Retreat;
                    _decisionTimer = Random.Range(0.40f, 0.65f);
                }
            }
        }
    }
}
