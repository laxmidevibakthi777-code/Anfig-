using System;
using AnimeLegends.Core;
using UnityEngine;

namespace AnimeLegends.Audio
{
    /// <summary>
    /// Lightweight zero-asset procedural PCM audio synthesizer for mobile Android.
    /// Generates crisp anime combat SFX and UI feedback clips at startup so Settings
    /// volume sliders work immediately with zero external audio bloat.
    /// </summary>
    public sealed class CombatSfxPlayer : MonoBehaviour
    {
        private const int SampleRate = 22050;

        public static CombatSfxPlayer Instance { get; private set; }

        private AudioSource _source;
        private AudioClip _uiClick;
        private AudioClip _swing;
        private AudioClip _hit;
        private AudioClip _special;
        private AudioClip _block;
        private AudioClip _jump;
        private AudioClip _land;
        private AudioClip _countdown;
        private AudioClip _victory;
        private AudioClip _defeat;

        public static CombatSfxPlayer EnsureInstance()
        {
            if (Instance != null) return Instance;
            var go = new GameObject("CombatSfxPlayer");
            DontDestroyOnLoad(go);
            Instance = go.AddComponent<CombatSfxPlayer>();
            return Instance;
        }

        private void Awake()
        {
            if (Instance != null && Instance != this)
            {
                Destroy(gameObject);
                return;
            }
            Instance = this;
            DontDestroyOnLoad(gameObject);

            _source = gameObject.AddComponent<AudioSource>();
            _source.playOnAwake = false;
            _source.spatialBlend = 0f;

            _uiClick = CreateTone("sfx_click", 0.06f, 680f, 980f, 0.28f, noiseMix: 0f);
            _swing = CreateTone("sfx_swing", 0.14f, 440f, 180f, 0.22f, noiseMix: 0.65f);
            _hit = CreateTone("sfx_hit", 0.16f, 220f, 58f, 0.50f, noiseMix: 0.45f);
            _special = CreateTone("sfx_special", 0.42f, 520f, 110f, 0.55f, noiseMix: 0.55f);
            _block = CreateTone("sfx_block", 0.14f, 1280f, 760f, 0.36f, noiseMix: 0.20f);
            _jump = CreateTone("sfx_jump", 0.12f, 210f, 520f, 0.24f, noiseMix: 0.10f);
            _land = CreateTone("sfx_land", 0.10f, 130f, 48f, 0.30f, noiseMix: 0.35f);
            _countdown = CreateTone("sfx_countdown", 0.16f, 880f, 880f, 0.32f, noiseMix: 0f);
            _victory = CreateChord("sfx_victory", 0.65f, new[] { 523.25f, 659.25f, 783.99f }, 0.34f);
            _defeat = CreateChord("sfx_defeat", 0.68f, new[] { 293.66f, 261.63f, 220.00f }, 0.32f);
        }

        public void PlayUiClick() => Play(_uiClick, 0.65f);
        public void PlaySwing() => Play(_swing, 0.72f);
        public void PlayHit() => Play(_hit, 0.95f);
        public void PlaySpecial() => Play(_special, 1.0f);
        public void PlayBlock() => Play(_block, 0.85f);
        public void PlayJump() => Play(_jump, 0.60f);
        public void PlayLand() => Play(_land, 0.55f);
        public void PlayCountdown() => Play(_countdown, 0.75f);
        public void PlayVictory() => Play(_victory, 0.95f);
        public void PlayDefeat() => Play(_defeat, 0.90f);

        private void Play(AudioClip clip, float gain)
        {
            if (_source == null || clip == null) return;
            float vol = Mathf.Clamp01(PlayerSessionState.SfxVolume * gain);
            if (vol <= 0.001f) return;
            _source.PlayOneShot(clip, vol);
        }

        private static AudioClip CreateTone(string name, float duration, float startHz, float endHz, float amplitude, float noiseMix)
        {
            int count = Mathf.Max(64, Mathf.RoundToInt(duration * SampleRate));
            var samples = new float[count];
            float phase = 0f;
            var rng = new System.Random(name.GetHashCode());

            for (int i = 0; i < count; i++)
            {
                float t = (float)i / count;
                float env = Mathf.Sin(Mathf.Min(1f, t * 14f) * Mathf.PI * 0.5f) * Mathf.Pow(1f - t, 1.6f);
                float freq = Mathf.Lerp(startHz, endHz, t);
                phase += (2f * Mathf.PI * freq) / SampleRate;
                float tone = Mathf.Sin(phase);
                float noise = (float)(rng.NextDouble() * 2.0 - 1.0);
                samples[i] = Mathf.Clamp((tone * (1f - noiseMix) + noise * noiseMix) * env * amplitude, -1f, 1f);
            }

            var clip = AudioClip.Create(name, count, 1, SampleRate, false);
            clip.SetData(samples, 0);
            return clip;
        }

        private static AudioClip CreateChord(string name, float duration, float[] freqs, float amplitude)
        {
            int count = Mathf.Max(128, Mathf.RoundToInt(duration * SampleRate));
            var samples = new float[count];
            float inv = freqs.Length > 0 ? 1f / freqs.Length : 1f;

            for (int i = 0; i < count; i++)
            {
                float t = (float)i / count;
                float env = Mathf.Sin(Mathf.Min(1f, t * 10f) * Mathf.PI * 0.5f) * Mathf.Pow(1f - t, 1.25f);
                float sum = 0f;
                for (int f = 0; f < freqs.Length; f++)
                {
                    float phase = 2f * Mathf.PI * freqs[f] * (i / (float)SampleRate);
                    sum += Mathf.Sin(phase) * inv;
                }
                samples[i] = Mathf.Clamp(sum * env * amplitude, -1f, 1f);
            }

            var clip = AudioClip.Create(name, count, 1, SampleRate, false);
            clip.SetData(samples, 0);
            return clip;
        }
    }
}
