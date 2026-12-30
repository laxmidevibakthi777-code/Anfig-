using System;
using System.Text;
using UnityEngine;
using UnityEngine.Rendering.Universal;

namespace AnimeLegends.Core
{
    public enum GameModeSelection
    {
        Practice,
        Online1v1,
        Online2v2
    }

    public enum GraphicsQualityTier
    {
        Low = 0,
        Medium = 1,
        High = 2
    }

    /// <summary>
    /// Persistent player profile, loadout, mode selection, and graphics/control settings
    /// backed by Unity PlayerPrefs. Callsign & region match server/src/gameServer.js rules.
    /// </summary>
    public static class PlayerSessionState
    {
        public static readonly string[] ValidRegions = { "ASIA_SE", "ASIA_EAST", "EUROPE", "NORTH_AMERICA" };

        private const string KeyFighter = "al_selected_fighter";
        private const string KeyCallsign = "al_callsign";
        private const string KeyRegion = "al_region";
        private const string KeyTargetFps = "al_target_fps";
        private const string KeyGraphicsTier = "al_graphics_tier";
        private const string KeyMasterVol = "al_master_vol";
        private const string KeySfxVol = "al_sfx_vol";
        private const string KeyCamSens = "al_cam_sens";
        private const string KeyShowFps = "al_show_fps";
        private const string KeyMatches = "al_matches";
        private const string KeyWins = "al_wins";
        private const string KeyLosses = "al_losses";
        private const string KeyServerUrl = "al_server_ws_url";

        public static GameModeSelection SelectedMode { get; set; } = GameModeSelection.Practice;

        public static string SelectedFighterId
        {
            get => PlayerPrefs.GetString(KeyFighter, "kairo");
            set
            {
                PlayerPrefs.SetString(KeyFighter, string.IsNullOrWhiteSpace(value) ? "kairo" : value.ToLowerInvariant());
                PlayerPrefs.Save();
            }
        }

        public static string Callsign
        {
            get => PlayerPrefs.GetString(KeyCallsign, "StrikerZero");
            set
            {
                PlayerPrefs.SetString(KeyCallsign, SanitizeCallsign(value));
                PlayerPrefs.Save();
            }
        }

        public static string Region
        {
            get => PlayerPrefs.GetString(KeyRegion, "ASIA_SE");
            set
            {
                string next = Array.IndexOf(ValidRegions, value) >= 0 ? value : "ASIA_SE";
                PlayerPrefs.SetString(KeyRegion, next);
                PlayerPrefs.Save();
            }
        }

        public static int TargetFps
        {
            get => PlayerPrefs.GetInt(KeyTargetFps, 60) <= 30 ? 30 : 60;
            set
            {
                int fps = value <= 30 ? 30 : 60;
                PlayerPrefs.SetInt(KeyTargetFps, fps);
                PlayerPrefs.Save();
                Application.targetFrameRate = fps;
            }
        }

        public static GraphicsQualityTier GraphicsTier
        {
            get => (GraphicsQualityTier)Mathf.Clamp(PlayerPrefs.GetInt(KeyGraphicsTier, (int)GraphicsQualityTier.Medium), 0, 2);
            set
            {
                PlayerPrefs.SetInt(KeyGraphicsTier, (int)value);
                PlayerPrefs.Save();
                ApplyGraphicsSettings();
            }
        }

        public static float MasterVolume
        {
            get => Mathf.Clamp01(PlayerPrefs.GetFloat(KeyMasterVol, 0.85f));
            set
            {
                float v = Mathf.Clamp01(value);
                PlayerPrefs.SetFloat(KeyMasterVol, v);
                PlayerPrefs.Save();
                AudioListener.volume = v;
            }
        }

        public static float SfxVolume
        {
            get => Mathf.Clamp01(PlayerPrefs.GetFloat(KeySfxVol, 0.90f));
            set
            {
                PlayerPrefs.SetFloat(KeySfxVol, Mathf.Clamp01(value));
                PlayerPrefs.Save();
            }
        }

        public static float CameraSensitivity
        {
            get => Mathf.Clamp(PlayerPrefs.GetFloat(KeyCamSens, 0.22f), 0.10f, 0.50f);
            set
            {
                PlayerPrefs.SetFloat(KeyCamSens, Mathf.Clamp(value, 0.10f, 0.50f));
                PlayerPrefs.Save();
            }
        }

        public static bool ShowFps
        {
            get => PlayerPrefs.GetInt(KeyShowFps, 1) == 1;
            set
            {
                PlayerPrefs.SetInt(KeyShowFps, value ? 1 : 0);
                PlayerPrefs.Save();
            }
        }

        public static string ServerUrlOverride
        {
            get => PlayerPrefs.GetString(KeyServerUrl, string.Empty);
            set
            {
                PlayerPrefs.SetString(KeyServerUrl, SanitizeWsUrl(value));
                PlayerPrefs.Save();
            }
        }

        public static int MatchesPlayed => PlayerPrefs.GetInt(KeyMatches, 0);
        public static int Wins => PlayerPrefs.GetInt(KeyWins, 0);
        public static int Losses => PlayerPrefs.GetInt(KeyLosses, 0);

        public static void RecordMatchResult(bool won)
        {
            PlayerPrefs.SetInt(KeyMatches, MatchesPlayed + 1);
            if (won) PlayerPrefs.SetInt(KeyWins, Wins + 1);
            else PlayerPrefs.SetInt(KeyLosses, Losses + 1);
            PlayerPrefs.Save();
        }

        public static void ApplyAllSettings()
        {
            Application.targetFrameRate = TargetFps;
            AudioListener.volume = MasterVolume;
            ApplyGraphicsSettings();
        }

        public static void ApplyGraphicsSettings()
        {
            if (QualitySettings.renderPipeline is not UniversalRenderPipelineAsset urp) return;

            switch (GraphicsTier)
            {
                case GraphicsQualityTier.Low:
                    urp.renderScale = 0.72f;
                    urp.shadowDistance = 16f;
                    urp.msaaSampleCount = 1;
                    break;
                case GraphicsQualityTier.Medium:
                    urp.renderScale = 0.90f;
                    urp.shadowDistance = 28f;
                    urp.msaaSampleCount = 2;
                    break;
                case GraphicsQualityTier.High:
                    urp.renderScale = 1.0f;
                    urp.shadowDistance = 42f;
                    urp.msaaSampleCount = 4;
                    break;
            }
        }

        public static void ResetSettingsToDefaults()
        {
            TargetFps = 60;
            GraphicsTier = GraphicsQualityTier.Medium;
            MasterVolume = 0.85f;
            SfxVolume = 0.90f;
            CameraSensitivity = 0.22f;
            ShowFps = true;
            ApplyAllSettings();
        }

        public static string SanitizeCallsign(string raw)
        {
            if (string.IsNullOrWhiteSpace(raw)) return "StrikerZero";
            var sb = new StringBuilder(18);
            foreach (char ch in raw.Trim())
            {
                if (ch >= 32 && ch <= 126 && sb.Length < 18)
                {
                    sb.Append(ch);
                }
            }
            return sb.Length == 0 ? "StrikerZero" : sb.ToString();
        }

        public static string SanitizeWsUrl(string raw)
        {
            if (string.IsNullOrWhiteSpace(raw)) return string.Empty;
            string trimmed = raw.Trim();
            if (trimmed.Equals("UNCONFIGURED", StringComparison.OrdinalIgnoreCase)) return string.Empty;
            if (Uri.TryCreate(trimmed, UriKind.Absolute, out Uri uri) &&
                (uri.Scheme == "wss" || uri.Scheme == "ws"))
            {
                return trimmed;
            }
            return string.Empty;
        }
    }
}
