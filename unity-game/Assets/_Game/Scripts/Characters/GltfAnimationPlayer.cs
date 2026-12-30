using System;
using System.Collections.Generic;
using UnityEngine;

namespace AnimeLegends.Characters
{
    /// <summary>
    /// Smoothly cross-fades skeletal animation clips loaded at runtime by glTFast
    /// via Unity's Animation component (supports all 15 rigged anime fighter clips).
    /// </summary>
    public sealed class GltfAnimationPlayer
    {
        private readonly Animation _animation;
        private readonly Dictionary<string, string> _clipLookup =
            new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);

        private string _currentClip;

        public GltfAnimationPlayer(GameObject modelRoot)
        {
            _animation = modelRoot != null ? modelRoot.GetComponentInChildren<Animation>(true) : null;
            if (_animation == null) return;

            foreach (AnimationState state in _animation)
            {
                if (state == null || string.IsNullOrEmpty(state.name)) continue;
                _clipLookup[state.name] = state.name;

                // Strip common glTF exporter prefixes if present
                int slashIdx = state.name.LastIndexOf('/');
                if (slashIdx >= 0 && slashIdx + 1 < state.name.Length)
                {
                    _clipLookup[state.name.Substring(slashIdx + 1)] = state.name;
                }

                bool shouldLoop =
                    state.name.IndexOf("idle", StringComparison.OrdinalIgnoreCase) >= 0 ||
                    state.name.IndexOf("walk", StringComparison.OrdinalIgnoreCase) >= 0 ||
                    state.name.IndexOf("run", StringComparison.OrdinalIgnoreCase) >= 0 ||
                    state.name.IndexOf("block", StringComparison.OrdinalIgnoreCase) >= 0;

                state.wrapMode = shouldLoop ? WrapMode.Loop : WrapMode.ClampForever;
            }
        }

        public bool HasAnimations => _animation != null && _clipLookup.Count > 0;

        public void Play(string clipName, float fadeLength = 0.14f, float speed = 1.0f, bool restartIfSame = false)
        {
            if (_animation == null || string.IsNullOrEmpty(clipName)) return;

            if (!TryResolveClip(clipName, out string resolved))
            {
                if (!TryResolveClip("idle", out resolved)) return;
            }

            if (!restartIfSame && string.Equals(_currentClip, resolved, StringComparison.Ordinal))
            {
                if (_animation[resolved] != null)
                {
                    _animation[resolved].speed = speed;
                }
                return;
            }

            AnimationState state = _animation[resolved];
            if (state != null)
            {
                state.speed = speed;
                if (restartIfSame)
                {
                    state.time = 0f;
                }
            }

            _currentClip = resolved;
            _animation.CrossFade(resolved, fadeLength, PlayMode.StopSameLayer);
        }

        private bool TryResolveClip(string desired, out string resolved)
        {
            if (_clipLookup.TryGetValue(desired, out resolved))
                return true;

            foreach (KeyValuePair<string, string> pair in _clipLookup)
            {
                if (pair.Key.IndexOf(desired, StringComparison.OrdinalIgnoreCase) >= 0)
                {
                    resolved = pair.Value;
                    return true;
                }
            }

            resolved = null;
            return false;
        }
    }
}
