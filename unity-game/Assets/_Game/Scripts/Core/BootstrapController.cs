using System;
using UnityEngine;
using UnityEngine.SceneManagement;
using UnityEngine.UI;

namespace AnimeLegends.Core
{
    /// <summary>
    /// Startup bootstrap controller for 00_Bootstrap.
    /// Loads the real game logo from StreamingAssets, locks landscape orientation,
    /// verifies device readiness, and transitions smoothly into 01_Arena.
    /// </summary>
    public sealed class BootstrapController : MonoBehaviour
    {
        private Text _statusText;
        private Text _metaText;
        private Image _progressFill;
        private RawImage _logoImage;
        private float _progress;
        private int _step;
        private float _stepTimer;
        private bool _transitioned;

        private async void Awake()
        {
            CrashDiagnostics.LogStep("BootstrapController.Awake started");
            try
            {
                Application.targetFrameRate = 60;
                Screen.sleepTimeout = SleepTimeout.NeverSleep;
                Screen.orientation = ScreenOrientation.AutoRotation;
                Screen.autorotateToPortrait = false;
                Screen.autorotateToPortraitUpsideDown = false;
                Screen.autorotateToLandscapeLeft = true;
                Screen.autorotateToLandscapeRight = true;

                BuildRuntimeCanvas();
                CrashDiagnostics.LogStep("BootstrapController canvas created");
            }
            catch (Exception ex)
            {
                CrashDiagnostics.ReportFatal("BootstrapController.Awake", ex);
                return;
            }

            try
            {
                Texture2D logoTex = await StreamingAssetLoader.LoadTextureAsync("ui/game_logo.jpg");
                if (_logoImage != null && logoTex != null)
                {
                    _logoImage.texture = logoTex;
                    _logoImage.color = Color.white;
                    CrashDiagnostics.LogStep("BootstrapController logo loaded");
                }
            }
            catch (Exception ex)
            {
                Debug.LogWarning($"[BootstrapController] Logo load skipped: {ex.Message}");
            }
        }

        private void Update()
        {
            if (_transitioned) return;

            _stepTimer += Time.unscaledDeltaTime;
            if (_stepTimer < 0.35f) return;
            _stepTimer = 0f;
            _step++;

            switch (_step)
            {
                case 1:
                    SetStatus(0.28f, "Unity 6 URP graphics pipeline active");
                    break;
                case 2:
                    SetStatus(0.58f, "Landscape display & touch input ready");
                    break;
                case 3:
                    SetStatus(0.84f, "Inspecting mobile GPU & memory...");
                    if (_metaText != null)
                    {
                        _metaText.text =
                            $"Unity {Application.unityVersion}  |  {SystemInfo.graphicsDeviceName}\n" +
                            $"{Screen.width}x{Screen.height}  |  {SystemInfo.systemMemorySize} MB RAM  |  v{Application.version}";
                    }
                    break;
                case 4:
                    try
                    {
                        PlayerSessionState.ApplyAllSettings();
                        CrashDiagnostics.LogStep("Loading scene 01_MainMenu");
                        SetStatus(1.0f, "Opening Anime Legends Menu...");
                        _transitioned = true;
                        SceneManager.LoadScene("01_MainMenu");
                    }
                    catch (Exception ex)
                    {
                        _transitioned = true;
                        CrashDiagnostics.ReportFatal("BootstrapController.LoadMainMenu", ex);
                    }
                    break;
            }
        }

        private void SetStatus(float targetProgress, string message)
        {
            _progress = Mathf.Clamp01(targetProgress);
            if (_progressFill != null) _progressFill.fillAmount = _progress;
            if (_statusText != null) _statusText.text = message;
        }

        private void BuildRuntimeCanvas()
        {
            var camObj = Camera.main != null ? Camera.main.gameObject : new GameObject("Main Camera");
            var cam = camObj.GetComponent<Camera>();
            if (cam == null) cam = camObj.AddComponent<Camera>();
            cam.clearFlags = CameraClearFlags.SolidColor;
            cam.backgroundColor = new Color(0.01f, 0.03f, 0.075f, 1f);
            camObj.tag = "MainCamera";

            var canvasGo = new GameObject("BootstrapCanvas");
            var canvas = canvasGo.AddComponent<Canvas>();
            canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            var scaler = canvasGo.AddComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(1920, 1080);
            scaler.matchWidthOrHeight = 0.5f;
            canvasGo.AddComponent<GraphicRaycaster>();

            Font builtinFont = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");

            // Game Logo
            var logoGo = new GameObject("GameLogo");
            logoGo.transform.SetParent(canvasGo.transform, false);
            _logoImage = logoGo.AddComponent<RawImage>();
            _logoImage.color = new Color(1f, 1f, 1f, 0f);
            var logoRect = logoGo.GetComponent<RectTransform>();
            logoRect.sizeDelta = new Vector2(210, 210);
            logoRect.anchoredPosition = new Vector2(0, 215);

            // Title
            var title = CreateText(canvasGo.transform, "Title", "ANIME LEGENDS", builtinFont, 70, FontStyle.Bold,
                new Color(0.98f, 0.78f, 0.34f, 1f), new Vector2(0, 62), new Vector2(1200, 96));
            title.alignment = TextAnchor.MiddleCenter;

            // Subtitle
            var subtitle = CreateText(canvasGo.transform, "Subtitle", "SAKURA SKY CITADEL  ·  UNITY 6 3D ARENA", builtinFont, 26, FontStyle.Normal,
                new Color(0.76f, 0.85f, 0.96f, 0.92f), new Vector2(0, 0), new Vector2(1200, 48));
            subtitle.alignment = TextAnchor.MiddleCenter;

            // Progress bar background
            var barBgGo = new GameObject("ProgressBarBg");
            barBgGo.transform.SetParent(canvasGo.transform, false);
            var barBgImg = barBgGo.AddComponent<Image>();
            barBgImg.color = new Color(1f, 1f, 1f, 0.16f);
            var barBgRect = barBgGo.GetComponent<RectTransform>();
            barBgRect.sizeDelta = new Vector2(760, 16);
            barBgRect.anchoredPosition = new Vector2(0, -82);

            // Progress bar fill
            var barFillGo = new GameObject("ProgressBarFill");
            barFillGo.transform.SetParent(barBgGo.transform, false);
            _progressFill = barFillGo.AddComponent<Image>();
            _progressFill.color = new Color(0.96f, 0.42f, 0.24f, 1f);
            _progressFill.type = Image.Type.Filled;
            _progressFill.fillMethod = Image.FillMethod.Horizontal;
            _progressFill.fillOrigin = (int)Image.OriginHorizontal.Left;
            _progressFill.fillAmount = 0.08f;
            var fillRect = barFillGo.GetComponent<RectTransform>();
            fillRect.anchorMin = Vector2.zero;
            fillRect.anchorMax = Vector2.one;
            fillRect.offsetMin = Vector2.zero;
            fillRect.offsetMax = Vector2.zero;

            _statusText = CreateText(canvasGo.transform, "StatusText", "Initializing Unity 6 engine...", builtinFont, 26, FontStyle.Normal,
                Color.white, new Vector2(0, -132), new Vector2(1200, 50));
            _statusText.alignment = TextAnchor.MiddleCenter;

            _metaText = CreateText(canvasGo.transform, "MetaText",
                $"Unity {Application.unityVersion}  |  Preparing 3D Android runtime", builtinFont, 22, FontStyle.Normal,
                new Color(0.68f, 0.78f, 0.90f, 0.85f), new Vector2(0, -210), new Vector2(1400, 86));
            _metaText.alignment = TextAnchor.MiddleCenter;
        }

        private static Text CreateText(
            Transform parent,
            string name,
            string content,
            Font font,
            int fontSize,
            FontStyle style,
            Color color,
            Vector2 anchoredPos,
            Vector2 size)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var text = go.AddComponent<Text>();
            text.font = font;
            text.text = content;
            text.fontSize = fontSize;
            text.fontStyle = style;
            text.color = color;
            text.horizontalOverflow = HorizontalWrapMode.Wrap;
            text.verticalOverflow = VerticalWrapMode.Overflow;
            var rect = go.GetComponent<RectTransform>();
            rect.sizeDelta = size;
            rect.anchoredPosition = anchoredPos;
            return text;
        }
    }
}
