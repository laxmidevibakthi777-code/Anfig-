using System;
using System.Threading.Tasks;
using AnimeLegends.Arena;
using AnimeLegends.Characters;
using AnimeLegends.Gameplay;
using AnimeLegends.InputUI;
using AnimeLegends.Networking;
using AnimeLegends.VFX;
using UnityEngine;
using UnityEngine.SceneManagement;
using UnityEngine.UI;

namespace AnimeLegends.Core
{
    /// <summary>
    /// Orchestrates the playable 02_Arena scene:
    /// loads Sakura Sky Citadel GLB, 3D VFX props, player fighter, sparring AI opponent,
    /// camera rig, CombatMatchManager, and full combat HUD.
    /// </summary>
    public sealed class ArenaSceneBootstrap : MonoBehaviour
    {
        private ArenaLoader _arenaLoader;
        private CombatVfxPool _vfxPool;
        private LocalFighterController _playerFighter;
        private LocalFighterController _opponentFighter;
        private FighterAiInput _aiInput;
        private CombatMatchManager _matchManager;
        private ThirdPersonCameraRig _cameraRig;
        private MobileTouchInput _touchInput;
        private OnlineArenaController _onlineController;
        private bool _isOnlineMatch;

        private GameObject _loadingOverlay;
        private Text _loadingText;
        private Image _loadingFill;
        private string _currentFighterId = "kairo";
        private bool _switchingFighter;

        private async void Start()
        {
            PlayerSessionState.ApplyAllSettings();
            _currentFighterId = PlayerSessionState.SelectedFighterId;
            Screen.sleepTimeout = SleepTimeout.NeverSleep;
            BuildLoadingOverlay();

            try
            {
                SetLoading(0.08f, "Initializing 3D camera, VFX & controls...");
                var camGo = Camera.main != null ? Camera.main.gameObject : new GameObject("Main Camera");
                var cam = camGo.GetComponent<Camera>();
                if (cam == null) cam = camGo.AddComponent<Camera>();
                cam.nearClipPlane = 0.25f;
                cam.farClipPlane = 160f;
                cam.fieldOfView = 52f;
                camGo.tag = "MainCamera";

                _cameraRig = camGo.GetComponent<ThirdPersonCameraRig>();
                if (_cameraRig == null) _cameraRig = camGo.AddComponent<ThirdPersonCameraRig>();

                var vfxGo = new GameObject("CombatVfxPool");
                vfxGo.transform.SetParent(transform, false);
                _vfxPool = vfxGo.AddComponent<CombatVfxPool>();
                await _vfxPool.LoadAllAsync();

                var inputGo = new GameObject("MobileTouchInput");
                inputGo.transform.SetParent(transform, false);
                _touchInput = inputGo.AddComponent<MobileTouchInput>();

                var arenaGo = new GameObject("ArenaLoader");
                arenaGo.transform.SetParent(transform, false);
                _arenaLoader = arenaGo.AddComponent<ArenaLoader>();

                SetLoading(0.28f, "Loading Sakura Sky Citadel (GLB)...");
                await _arenaLoader.LoadArenaAsync();
                if (!_arenaLoader.IsLoaded)
                {
                    SetLoading(1.0f, _arenaLoader.StatusMessage);
                    return;
                }

                MultiplayerManager mp = MultiplayerManager.Instance;
                _isOnlineMatch = PlayerSessionState.SelectedMode != GameModeSelection.Practice &&
                    mp != null && mp.IsAuthenticated && (mp.LastMatchStarted != null || mp.CurrentRoom != null);

                if (_isOnlineMatch)
                {
                    SetLoading(0.65f, "Spawning online fighters...");
                    var onlineGo = new GameObject("OnlineArenaController");
                    onlineGo.transform.SetParent(transform, false);
                    _onlineController = onlineGo.AddComponent<OnlineArenaController>();
                    await _onlineController.InitializeAsync(mp, _touchInput, _cameraRig, _vfxPool);

                    SetLoading(0.95f, "Binding online combat HUD...");
                    _touchInput.BindOnline(_onlineController, _cameraRig);
                }
                else
                {
                    if (PlayerSessionState.SelectedMode != GameModeSelection.Practice)
                    {
                        SetLoading(1.0f, "No active online match. Returning to lobby...");
                        await Task.Delay(900);
                        SceneManager.LoadScene("01_MainMenu");
                        return;
                    }

                    _touchInput.OnSwitchFighterClicked += () => _ = SwitchFighterAsync();

                    var p1Go = new GameObject("PlayerFighter");
                    p1Go.transform.SetParent(transform, false);
                    _playerFighter = p1Go.AddComponent<LocalFighterController>();
                    _playerFighter.Initialize(_touchInput, _cameraRig, _vfxPool, ArenaCollisionWorld.P1SpawnServer, 90f);
                    _cameraRig.Target = _playerFighter.transform;

                    var p2Go = new GameObject("OpponentFighter");
                    p2Go.transform.SetParent(transform, false);
                    _aiInput = p2Go.AddComponent<FighterAiInput>();
                    _opponentFighter = p2Go.AddComponent<LocalFighterController>();
                    _opponentFighter.UseWorldSpaceInput = true;
                    _opponentFighter.Initialize(_aiInput, _cameraRig, _vfxPool, ArenaCollisionWorld.P2SpawnServer, -90f);
                    _aiInput.Bind(_opponentFighter, _playerFighter);

                    SetLoading(0.62f, $"Spawning {_currentFighterId.ToUpperInvariant()}...");
                    await _playerFighter.LoadFighterAsync(_currentFighterId);

                    FighterProfile opponentProfile = FighterCatalog.GetNext(_currentFighterId);
                    SetLoading(0.82f, $"Spawning rival {opponentProfile.Name}...");
                    await _opponentFighter.LoadFighterAsync(opponentProfile.Id);

                    var matchGo = new GameObject("CombatMatchManager");
                    matchGo.transform.SetParent(transform, false);
                    _matchManager = matchGo.AddComponent<CombatMatchManager>();
                    _matchManager.Initialize(_playerFighter, _opponentFighter, _aiInput, _cameraRig, _vfxPool);

                    SetLoading(0.95f, "Binding combat HUD...");
                    _touchInput.Bind(_playerFighter, _cameraRig, _opponentFighter, _matchManager);
                }

                SetLoading(1.0f, "Ready!");
                await Task.Delay(180);
                if (_loadingOverlay != null) _loadingOverlay.SetActive(false);
            }
            catch (Exception ex)
            {
                Debug.LogError($"[ArenaSceneBootstrap] Fatal arena error: {ex}");
                SetLoading(1.0f, $"Error loading arena: {ex.Message}");
            }
        }

        private async Task SwitchFighterAsync()
        {
            if (_switchingFighter || _playerFighter == null) return;
            _switchingFighter = true;
            try
            {
                FighterProfile next = FighterCatalog.GetNext(_currentFighterId);
                _currentFighterId = next.Id;
                PlayerSessionState.SelectedFighterId = next.Id;
                await _playerFighter.LoadFighterAsync(_currentFighterId);
            }
            finally
            {
                _switchingFighter = false;
            }
        }

        private void SetLoading(float progress, string status)
        {
            if (_loadingFill != null) _loadingFill.fillAmount = Mathf.Clamp01(progress);
            if (_loadingText != null) _loadingText.text = status;
        }

        private void BuildLoadingOverlay()
        {
            _loadingOverlay = new GameObject("ArenaLoadingCanvas");
            var canvas = _loadingOverlay.AddComponent<Canvas>();
            canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            canvas.sortingOrder = 100;
            var scaler = _loadingOverlay.AddComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(1920, 1080);
            scaler.matchWidthOrHeight = 0.5f;

            var bgGo = new GameObject("Bg");
            bgGo.transform.SetParent(_loadingOverlay.transform, false);
            var bgImg = bgGo.AddComponent<Image>();
            bgImg.color = new Color(0.01f, 0.03f, 0.075f, 1f);
            var bgRect = bgGo.GetComponent<RectTransform>();
            bgRect.anchorMin = Vector2.zero;
            bgRect.anchorMax = Vector2.one;
            bgRect.offsetMin = Vector2.zero;
            bgRect.offsetMax = Vector2.zero;

            Font font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");

            var titleGo = new GameObject("Title");
            titleGo.transform.SetParent(_loadingOverlay.transform, false);
            var title = titleGo.AddComponent<Text>();
            title.font = font;
            title.text = "SAKURA SKY CITADEL";
            title.fontSize = 54;
            title.fontStyle = FontStyle.Bold;
            title.alignment = TextAnchor.MiddleCenter;
            title.color = new Color(0.98f, 0.80f, 0.36f, 1f);
            var tRect = titleGo.GetComponent<RectTransform>();
            tRect.sizeDelta = new Vector2(1200, 80);
            tRect.anchoredPosition = new Vector2(0, 85);

            var barBgGo = new GameObject("BarBg");
            barBgGo.transform.SetParent(_loadingOverlay.transform, false);
            var barBg = barBgGo.AddComponent<Image>();
            barBg.color = new Color(1f, 1f, 1f, 0.16f);
            var barRect = barBgGo.GetComponent<RectTransform>();
            barRect.sizeDelta = new Vector2(760, 16);
            barRect.anchoredPosition = new Vector2(0, -10);

            var fillGo = new GameObject("BarFill");
            fillGo.transform.SetParent(barBgGo.transform, false);
            _loadingFill = fillGo.AddComponent<Image>();
            _loadingFill.color = new Color(0.96f, 0.42f, 0.24f, 1f);
            _loadingFill.type = Image.Type.Filled;
            _loadingFill.fillMethod = Image.FillMethod.Horizontal;
            _loadingFill.fillAmount = 0.05f;
            var fRect = fillGo.GetComponent<RectTransform>();
            fRect.anchorMin = Vector2.zero;
            fRect.anchorMax = Vector2.one;
            fRect.offsetMin = Vector2.zero;
            fRect.offsetMax = Vector2.zero;

            var statusGo = new GameObject("Status");
            statusGo.transform.SetParent(_loadingOverlay.transform, false);
            _loadingText = statusGo.AddComponent<Text>();
            _loadingText.font = font;
            _loadingText.text = "Preparing arena...";
            _loadingText.fontSize = 26;
            _loadingText.alignment = TextAnchor.MiddleCenter;
            _loadingText.color = Color.white;
            var sRect = statusGo.GetComponent<RectTransform>();
            sRect.sizeDelta = new Vector2(1200, 50);
            sRect.anchoredPosition = new Vector2(0, -64);
        }
    }
}
