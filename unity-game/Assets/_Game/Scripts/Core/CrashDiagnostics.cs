using System;
using System.IO;
using System.Text;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.InputSystem.UI;
using UnityEngine.SceneManagement;
using UnityEngine.UI;

namespace AnimeLegends.Core
{
    /// <summary>
    /// Early-boot diagnostic logger and fatal exception reporter for Android devices.
    /// Captures startup milestones, device capabilities, and uncaught exceptions into
    /// Application.persistentDataPath/startup_crash_log.txt and ADB logcat ([AL_DIAG]).
    /// Shows a readable diagnostic panel if a fatal C# exception occurs at startup.
    /// </summary>
    public sealed class CrashDiagnostics : MonoBehaviour
    {
        private const int MaxLogChars = 16000;
        private static CrashDiagnostics _instance;
        private static readonly object FileLock = new object();
        private static string _logPath;
        private static readonly StringBuilder _recentErrors = new StringBuilder();
        private static bool _hasFatalError;
        private static bool _hooksRegistered;

        private GameObject _overlay;
        private Text _errorBody;

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.BeforeSceneLoad)]
        private static void InitializeBeforeSceneLoad()
        {
            if (_hooksRegistered) return;
            _hooksRegistered = true;

            try
            {
                _logPath = Path.Combine(Application.persistentDataPath, "startup_crash_log.txt");
                lock (FileLock)
                {
                    File.WriteAllText(_logPath, $"=== ANIME LEGENDS STARTUP LOG ({DateTime.UtcNow:O}) ===\n");
                }
            }
            catch
            {
                _logPath = null;
            }

            Application.logMessageReceivedThreaded += HandleUnityLog;
            AppDomain.CurrentDomain.UnhandledException += HandleUnhandledException;

            LogDeviceBanner();

            var go = new GameObject("CrashDiagnostics");
            DontDestroyOnLoad(go);
            _instance = go.AddComponent<CrashDiagnostics>();
        }

        public static void LogStep(string message)
        {
            string line = $"[{DateTime.UtcNow:HH:mm:ss.fff}] STEP: {message}";
            Debug.Log($"[AL_DIAG] {line}");
            AppendToFile(line);
        }

        public static void ReportFatal(string context, Exception ex)
        {
            string msg = $"FATAL [{context}]: {ex.GetType().Name}: {ex.Message}\n{ex.StackTrace}";
            Debug.LogError($"[AL_DIAG] {msg}");
            AppendToFile(msg);
            RecordErrorText(msg);
        }

        private static void LogDeviceBanner()
        {
            var sb = new StringBuilder();
            sb.AppendLine($"Unity: {Application.unityVersion} | Platform: {Application.platform} | Debug: {Debug.isDebugBuild}");
            sb.AppendLine($"OS: {SystemInfo.operatingSystem}");
            sb.AppendLine($"Device: {SystemInfo.deviceModel} | CPU: {SystemInfo.processorType} ({SystemInfo.processorCount} cores)");
            sb.AppendLine($"RAM: {SystemInfo.systemMemorySize} MB | VRAM: {SystemInfo.graphicsMemorySize} MB");
            sb.AppendLine($"GPU: {SystemInfo.graphicsDeviceName} | API: {SystemInfo.graphicsDeviceType} ({SystemInfo.graphicsDeviceVersion})");
            sb.AppendLine($"Screen: {Screen.width}x{Screen.height} | DPI: {Screen.dpi}");
            sb.AppendLine($"StreamingAssets: {Application.streamingAssetsPath}");
            sb.AppendLine($"PersistentData: {Application.persistentDataPath}");
            string text = sb.ToString();
            Debug.Log($"[AL_DIAG]\n{text}");
            AppendToFile(text);
        }

        private static void HandleUnityLog(string condition, string stackTrace, LogType type)
        {
            if (type == LogType.Exception || type == LogType.Error || type == LogType.Assert)
            {
                string entry = $"[{DateTime.UtcNow:HH:mm:ss.fff}] {type}: {condition}\n{stackTrace}";
                AppendToFile(entry);
                if (type == LogType.Exception)
                {
                    RecordErrorText(entry);
                }
            }
        }

        private static void HandleUnhandledException(object sender, UnhandledExceptionEventArgs args)
        {
            string entry = $"UNHANDLED (terminating={args.IsTerminating}): {args.ExceptionObject}";
            AppendToFile(entry);
            RecordErrorText(entry);
        }

        private static void AppendToFile(string text)
        {
            if (string.IsNullOrEmpty(_logPath)) return;
            try
            {
                lock (FileLock)
                {
                    File.AppendAllText(_logPath, text + "\n");
                }
            }
            catch
            {
                // Never throw from logger
            }
        }

        private static void RecordErrorText(string text)
        {
            lock (_recentErrors)
            {
                if (_recentErrors.Length < MaxLogChars)
                {
                    _recentErrors.AppendLine(text);
                }
                _hasFatalError = true;
            }
        }

        private void Update()
        {
            if (!_hasFatalError) return;
            _hasFatalError = false;

            string snapshot;
            lock (_recentErrors)
            {
                snapshot = _recentErrors.ToString();
            }

            if (_overlay == null) BuildOverlay();
            if (_errorBody != null)
            {
                _errorBody.text = $"Log saved to:\n{_logPath ?? "unavailable"}\n\n{snapshot}";
            }
            if (_overlay != null) _overlay.SetActive(true);
        }

        private void BuildOverlay()
        {
            _overlay = new GameObject("CrashDiagnosticOverlay");
            _overlay.transform.SetParent(transform, false);
            var canvas = _overlay.AddComponent<Canvas>();
            canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            canvas.sortingOrder = 999;
            var scaler = _overlay.AddComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(1920f, 1080f);
            scaler.matchWidthOrHeight = 0.5f;
            _overlay.AddComponent<GraphicRaycaster>();

            try
            {
                if (FindFirstObjectByType<EventSystem>() == null)
                {
                    var es = new GameObject("CrashDiagnosticEventSystem");
                    es.transform.SetParent(_overlay.transform, false);
                    es.AddComponent<EventSystem>();
                    es.AddComponent<InputSystemUIInputModule>();
                }
            }
            catch
            {
                // Keep diagnostic text visible even if EventSystem creation fails
            }

            var bg = new GameObject("Bg");
            bg.transform.SetParent(_overlay.transform, false);
            bg.AddComponent<Image>().color = new Color(0.06f, 0.01f, 0.02f, 0.96f);
            var bgRect = bg.GetComponent<RectTransform>();
            bgRect.anchorMin = Vector2.zero;
            bgRect.anchorMax = Vector2.one;
            bgRect.offsetMin = Vector2.zero;
            bgRect.offsetMax = Vector2.zero;

            Font font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");

            var titleGo = new GameObject("Title");
            titleGo.transform.SetParent(_overlay.transform, false);
            var title = titleGo.AddComponent<Text>();
            title.font = font;
            title.text = "STARTUP ERROR REPORT";
            title.fontSize = 42;
            title.fontStyle = FontStyle.Bold;
            title.color = new Color(1f, 0.42f, 0.36f, 1f);
            title.alignment = TextAnchor.MiddleLeft;
            var tr = titleGo.GetComponent<RectTransform>();
            tr.anchorMin = new Vector2(0f, 1f);
            tr.anchorMax = new Vector2(1f, 1f);
            tr.pivot = new Vector2(0.5f, 1f);
            tr.anchoredPosition = new Vector2(0f, -32f);
            tr.sizeDelta = new Vector2(-120f, 64f);

            var bodyGo = new GameObject("ErrorBody");
            bodyGo.transform.SetParent(_overlay.transform, false);
            _errorBody = bodyGo.AddComponent<Text>();
            _errorBody.font = font;
            _errorBody.fontSize = 20;
            _errorBody.color = Color.white;
            _errorBody.horizontalOverflow = HorizontalWrapMode.Wrap;
            _errorBody.verticalOverflow = VerticalWrapMode.Truncate;
            var br = bodyGo.GetComponent<RectTransform>();
            br.anchorMin = new Vector2(0.04f, 0.16f);
            br.anchorMax = new Vector2(0.96f, 0.86f);
            br.offsetMin = Vector2.zero;
            br.offsetMax = Vector2.zero;

            var retryGo = new GameObject("RetryBtn");
            retryGo.transform.SetParent(_overlay.transform, false);
            retryGo.AddComponent<Image>().color = new Color(0.20f, 0.72f, 0.46f, 1f);
            var btn = retryGo.AddComponent<Button>();
            btn.onClick.AddListener(() =>
            {
                _overlay.SetActive(false);
                lock (_recentErrors) { _recentErrors.Clear(); }
                SceneManager.LoadScene(0);
            });
            var rr = retryGo.GetComponent<RectTransform>();
            rr.anchorMin = new Vector2(0.5f, 0f);
            rr.anchorMax = new Vector2(0.5f, 0f);
            rr.pivot = new Vector2(0.5f, 0f);
            rr.anchoredPosition = new Vector2(0f, 34f);
            rr.sizeDelta = new Vector2(320f, 76f);

            var rLabelGo = new GameObject("Label");
            rLabelGo.transform.SetParent(retryGo.transform, false);
            var rl = rLabelGo.AddComponent<Text>();
            rl.font = font;
            rl.text = "RETRY STARTUP";
            rl.fontSize = 24;
            rl.fontStyle = FontStyle.Bold;
            rl.color = Color.white;
            rl.alignment = TextAnchor.MiddleCenter;
            var rlr = rLabelGo.GetComponent<RectTransform>();
            rlr.anchorMin = Vector2.zero;
            rlr.anchorMax = Vector2.one;
            rlr.offsetMin = Vector2.zero;
            rlr.offsetMax = Vector2.zero;
        }
    }
}
