using AnimeLegends.Arena;
using UnityEngine;

namespace AnimeLegends.Gameplay
{
    /// <summary>
    /// Smooth collision-aware third-person mobile camera rig aligned with
    /// Sakura Sky Citadel boundaries, bridges, statues, and pagoda roofs.
    /// </summary>
    [RequireComponent(typeof(Camera))]
    public sealed class ThirdPersonCameraRig : MonoBehaviour
    {
        public Transform Target { get; set; }
        public float Distance { get; set; } = 6.2f;
        public float PivotHeight { get; set; } = 1.55f;
        public float YawDegrees { get; private set; } = 180f;
        public float PitchDegrees { get; private set; } = 16f;

        private Vector3 _smoothedPos;
        private bool _initialized;
        private float _shakeIntensity;

        public void AddOrbitDelta(Vector2 dragDeltaPixels, float sensitivity = 0.22f)
        {
            YawDegrees += dragDeltaPixels.x * sensitivity;
            PitchDegrees = Mathf.Clamp(PitchDegrees - dragDeltaPixels.y * sensitivity * 0.72f, 4f, 48f);
        }

        public void TriggerShake(float intensity)
        {
            _shakeIntensity = Mathf.Max(_shakeIntensity, intensity);
        }

        public void SnapToTarget()
        {
            if (Target == null) return;
            YawDegrees = Target.eulerAngles.y;
            Vector3 desired = ComputeDesiredPosition(out Vector3 pivot);
            _smoothedPos = ArenaCollisionWorld.ResolveCameraPositionUnity(pivot, desired);
            transform.position = _smoothedPos;
            transform.LookAt(pivot);
            _initialized = true;
        }

        private void LateUpdate()
        {
            if (Target == null) return;

            Vector3 desired = ComputeDesiredPosition(out Vector3 pivot);
            Vector3 resolved = ArenaCollisionWorld.ResolveCameraPositionUnity(pivot, desired);

            if (!_initialized)
            {
                _smoothedPos = resolved;
                _initialized = true;
            }
            else
            {
                float blend = 1f - Mathf.Exp(-10.5f * Time.deltaTime);
                _smoothedPos = Vector3.Lerp(_smoothedPos, resolved, blend);
            }

            Vector3 shakeOffset = Vector3.zero;
            if (_shakeIntensity > 0.001f)
            {
                shakeOffset = Random.insideUnitSphere * _shakeIntensity;
                _shakeIntensity = Mathf.MoveTowards(_shakeIntensity, 0f, Time.deltaTime * 2.2f);
            }

            transform.position = _smoothedPos + shakeOffset;
            transform.LookAt(pivot);
        }

        private Vector3 ComputeDesiredPosition(out Vector3 pivot)
        {
            pivot = Target.position + Vector3.up * PivotHeight;
            Quaternion orbit = Quaternion.Euler(PitchDegrees, YawDegrees, 0f);
            return pivot + orbit * (Vector3.back * Distance);
        }
    }
}
