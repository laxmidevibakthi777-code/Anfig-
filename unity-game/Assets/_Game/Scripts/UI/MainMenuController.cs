using System;
using AnimeLegends.Characters;
using AnimeLegends.Core;
using AnimeLegends.Networking;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.InputSystem;
using UnityEngine.InputSystem.UI;
using UnityEngine.SceneManagement;
using UnityEngine.UI;

namespace AnimeLegends.UI
{
    /// <summary>
    /// Controller for 01_MainMenu.unity combining a real 3D character showcase turntable
    /// with responsive landscape navigation across Home, Mode Select, Character Select,
    /// Multiplayer Lobby (1v1 / 2v2), Profile, and Settings.
    /// </summary>
    public sealed class MainMenuController : MonoBehaviour
    {
        private HeroShowcaseRig _showcase;
        private GameObject _homePanel;
        private GameObject _modePanel;
        private GameObject _charPanel;
        private GameObject _lobbyPanel;
        private GameObject _profilePanel;
        private GameObject _settingsPanel;

        private RawImage _logoImage;
        private Text _toastText;
        private Text _homeHeroBadge;
        private Text _charDetailTitle;
        private Text _charDetailBody;
        private Button _charConfirmBtn;
        private Text _lobbyModeBadge;
        private Text _lobbyStatusText;
        private Transform _lobbySlotsRoot;

        private string _previewFighterId;
        private float _toastTimer;

        private async void Start()
        {
            CrashDiagnostics.LogStep("MainMenuController.Start started");
            try
            {
                PlayerSessionState.ApplyAllSettings();
                _previewFighterId = PlayerSessionState.SelectedFighterId;

                EnsureEventSystem();

                var rigGo = new GameObject("HeroShowcaseRig");
                rigGo.transform.SetParent(transform, false);
                _showcase = rigGo.AddComponent<HeroShowcaseRig>();
                _showcase.InitializeStudioCamera();

                BuildUi();
                BindMultiplayerEvents();
                ShowPanel(_homePanel, 0.56f);
                CrashDiagnostics.LogStep("MainMenuController UI ready");
            }
            catch (Exception ex)
            {
                CrashDiagnostics.ReportFatal("MainMenuController.Start", ex);
                return;
            }

            // Yield two frames so Android graphics context & UI surface settle before glTFast runs
            await System.Threading.Tasks.Task.Yield();
            await System.Threading.Tasks.Task.Yield();

            try
            {
                await LoadLogoAsync();
                if (_showcase != null)
                {
                    await _showcase.LoadPedestalAsync();
                    await _showcase.ShowFighterAsync(_previewFighterId);
                }
                CrashDiagnostics.LogStep("MainMenuController 3D showcase loaded");
            }
            catch (Exception ex)
            {
                Debug.LogWarning($"[MainMenuController] Non-fatal showcase load issue: {ex.Message}");
            }
        }

        private void BindMultiplayerEvents()
        {
            MultiplayerManager mp = MultiplayerManager.EnsureInstance();
            mp.OnStatusChanged += HandleMpStatus;
            mp.OnRoomStateUpdated += HandleRoomStateUpdated;
            mp.OnRoomLeft += HandleRoomLeft;
            mp.OnMatchStarted += HandleMatchStarted;
            if (_lobbyStatusText != null && !string.IsNullOrEmpty(mp.LastStatusMessage))
            {
                _lobbyStatusText.text = mp.LastStatusMessage;
            }
        }

        private void HandleMpStatus(string msg)
        {
            if (_lobbyStatusText != null) _lobbyStatusText.text = msg;
        }

        private void HandleRoomStateUpdated(PacketEnvelope room)
        {
            if (room == null) return;
            GameModeSelection mode = string.Equals(room.MatchSize, "2V2", StringComparison.OrdinalIgnoreCase)
                ? GameModeSelection.Online2v2
                : GameModeSelection.Online1v1;
            PlayerSessionState.SelectedMode = mode;
            if (_lobbyModeBadge != null)
            {
                _lobbyModeBadge.text = $"ROOM {room.RoomCode}  ·  {(mode == GameModeSelection.Online2v2 ? "2V2" : "1V1")}";
            }
            if (_lobbySlotsRoot != null)
            {
                MenuSubPanels.PopulateLobbySlots(_lobbySlotsRoot, mode, room.Players, MultiplayerManager.Instance?.LocalUid);
            }
        }

        private void HandleRoomLeft()
        {
            RefreshLobbyView();
        }

        private void HandleMatchStarted(PacketEnvelope pkt)
        {
            if (pkt == null) return;
            PlayerSessionState.SelectedMode = string.Equals(pkt.MatchSize, "2V2", StringComparison.OrdinalIgnoreCase)
                ? GameModeSelection.Online2v2
                : GameModeSelection.Online1v1;
            SceneManager.LoadScene("02_Arena");
        }

        private void OnDestroy()
        {
            if (MultiplayerManager.Instance != null)
            {
                MultiplayerManager.Instance.OnStatusChanged -= HandleMpStatus;
                MultiplayerManager.Instance.OnRoomStateUpdated -= HandleRoomStateUpdated;
                MultiplayerManager.Instance.OnRoomLeft -= HandleRoomLeft;
                MultiplayerManager.Instance.OnMatchStarted -= HandleMatchStarted;
            }
        }

        private void Update()
        {
            if (Keyboard.current != null && Keyboard.current.escapeKey.wasPressedThisFrame &&
                _homePanel != null && !_homePanel.activeSelf)
            {
                ShowPanel(_homePanel, 0.56f);
            }

            if (_toastTimer > 0f)
            {
                _toastTimer -= Time.unscaledDeltaTime;
                if (_toastTimer <= 0f && _toastText != null)
                {
                    _toastText.text = string.Empty;
                }
            }
        }

        private async System.Threading.Tasks.Task LoadLogoAsync()
        {
            try
            {
                Texture2D tex = await StreamingAssetLoader.LoadTextureAsync("ui/game_logo.jpg");
                if (_logoImage != null && tex != null)
                {
                    _logoImage.texture = tex;
                    _logoImage.color = Color.white;
                }
            }
            catch (Exception ex)
            {
                Debug.LogWarning($"[MainMenuController] Logo skipped: {ex.Message}");
            }
        }

        private void BuildUi()
        {
            Canvas canvas = UiFactory.CreateOverlayCanvas(transform, "MainMenuCanvas", 0);

            // Touch drag zone behind panels on the right half to spin the 3D fighter
            var dragZone = UiFactory.CreatePanel(canvas.transform, "ShowcaseDragZone", new Color(0, 0, 0, 0),
                new Vector2(0.42f, 0f), Vector2.one, new Vector2(0.5f, 0.5f), Vector2.zero, Vector2.zero);
            var dragRelay = dragZone.AddComponent<ShowcaseDragRelay>();
            dragRelay.OnDragX += dx => _showcase?.OrbitBy(dx);

            // HOME PANEL
            _homePanel = BuildHomePanel(canvas.transform);

            // MODE SELECT
            _modePanel = MenuSubPanels.BuildModeSelect(
                canvas.transform,
                onBack: () => ShowPanel(_homePanel, 0.56f),
                onPractice: LaunchPracticeArena,
                onSelectOnline: mode =>
                {
                    PlayerSessionState.SelectedMode = mode;
                    RefreshLobbyView();
                    ShowPanel(_lobbyPanel, 0.56f);
                });

            // CHARACTER SELECT
            _charPanel = MenuSubPanels.BuildCharacterSelect(
                canvas.transform,
                onBack: () =>
                {
                    _previewFighterId = PlayerSessionState.SelectedFighterId;
                    _ = _showcase.ShowFighterAsync(_previewFighterId);
                    RefreshHomeBadge();
                    ShowPanel(_homePanel, 0.56f);
                },
                onPreviewFighter: id =>
                {
                    _previewFighterId = id;
                    UpdateCharacterInfo(id);
                    _ = _showcase.ShowFighterAsync(id);
                },
                onConfirmFighter: _ =>
                {
                    PlayerSessionState.SelectedFighterId = _previewFighterId;
                    if (MultiplayerManager.Instance != null && MultiplayerManager.Instance.IsAuthenticated)
                    {
                        _ = MultiplayerManager.Instance.SetFighterAsync(_previewFighterId);
                    }
                    UpdateCharacterInfo(_previewFighterId);
                    RefreshHomeBadge();
                    ShowToast($"Equipped {FighterCatalog.FindById(_previewFighterId).Name}!");
                },
                out _charDetailTitle,
                out _charDetailBody,
                out _charConfirmBtn);

            // MULTIPLAYER LOBBY (1v1 / 2v2)
            _lobbyPanel = MenuSubPanels.BuildLobby(
                canvas.transform,
                onBack: () => ShowPanel(_homePanel, 0.56f),
                onToggleMode: mode =>
                {
                    PlayerSessionState.SelectedMode = mode;
                    RefreshLobbyView();
                },
                onStatusAction: msg =>
                {
                    if (_lobbyStatusText != null) _lobbyStatusText.text = msg;
                },
                out _lobbyModeBadge,
                out _lobbyStatusText,
                out _lobbySlotsRoot);

            // PROFILE
            _profilePanel = MenuSubPanels.BuildProfile(canvas.transform, () => ShowPanel(_homePanel, 0.56f), ShowToast);

            // SETTINGS
            _settingsPanel = MenuSubPanels.BuildSettings(canvas.transform, () => ShowPanel(_homePanel, 0.56f), ShowToast);

            // Global toast notification
            _toastText = UiFactory.CreateText(canvas.transform, "ToastText", "", 24, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleCenter, new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(0f, 18f), new Vector2(1000f, 44f));

            UpdateCharacterInfo(_previewFighterId);
            RefreshHomeBadge();
            RefreshLobbyView();
        }

        private GameObject BuildHomePanel(Transform parent)
        {
            var panel = UiFactory.CreateFullStretchPanel(parent, "HomePanel", new Color(0.01f, 0.025f, 0.06f, 0.25f));

            // Logo + Title top-left
            var logoGo = new GameObject("MenuLogo");
            logoGo.transform.SetParent(panel.transform, false);
            _logoImage = logoGo.AddComponent<RawImage>();
            _logoImage.color = new Color(1f, 1f, 1f, 0f);
            var lRect = logoGo.GetComponent<RectTransform>();
            lRect.anchorMin = new Vector2(0f, 1f);
            lRect.anchorMax = new Vector2(0f, 1f);
            lRect.pivot = new Vector2(0f, 1f);
            lRect.anchoredPosition = new Vector2(58f, -44f);
            lRect.sizeDelta = new Vector2(124f, 124f);

            UiFactory.CreateText(panel.transform, "GameTitle", "ANIME LEGENDS", 54, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(204f, -48f), new Vector2(760f, 66f));

            UiFactory.CreateText(panel.transform, "GameSubtitle", "SAKURA SKY CITADEL  ·  3D ARENA", 22, FontStyle.Bold, UiFactory.Muted,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(206f, -112f), new Vector2(760f, 38f));

            _homeHeroBadge = UiFactory.CreateText(panel.transform, "HomeHeroBadge", "", 22, FontStyle.Bold, UiFactory.Cyan,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -196f), new Vector2(680f, 40f));

            // Left menu navigation buttons
            UiFactory.CreateButton(panel.transform, "BtnPlay", "PLAY  ·  ARENA MODES", UiFactory.Crimson, Color.white, 30,
                new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(60f, 118f), new Vector2(540f, 94f),
                () => ShowPanel(_modePanel, 0.56f));

            UiFactory.CreateButton(panel.transform, "BtnCharacters", "CHARACTER SELECT", UiFactory.CardBg, UiFactory.Gold, 26,
                new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(60f, 4f), new Vector2(540f, 80f),
                () =>
                {
                    _previewFighterId = PlayerSessionState.SelectedFighterId;
                    UpdateCharacterInfo(_previewFighterId);
                    ShowPanel(_charPanel, 0.62f);
                });

            UiFactory.CreateButton(panel.transform, "BtnLobby", "ONLINE LOBBY  (1V1 / 2V2)", UiFactory.CardBg, Color.white, 24,
                new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(60f, -92f), new Vector2(540f, 76f),
                () =>
                {
                    RefreshLobbyView();
                    ShowPanel(_lobbyPanel, 0.56f);
                });

            UiFactory.CreateButton(panel.transform, "BtnProfile", "PROFILE", UiFactory.CardAlt, Color.white, 24,
                new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(60f, -188f), new Vector2(260f, 72f),
                () => ShowPanel(_profilePanel, 0.56f));

            UiFactory.CreateButton(panel.transform, "BtnSettings", "SETTINGS", UiFactory.CardAlt, Color.white, 24,
                new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(340f, -188f), new Vector2(260f, 72f),
                () => ShowPanel(_settingsPanel, 0.56f));

            return panel;
        }

        private void ShowPanel(GameObject target, float showcaseX)
        {
            _homePanel.SetActive(target == _homePanel);
            _modePanel.SetActive(target == _modePanel);
            _charPanel.SetActive(target == _charPanel);
            _lobbyPanel.SetActive(target == _lobbyPanel);
            _profilePanel.SetActive(target == _profilePanel);
            _settingsPanel.SetActive(target == _settingsPanel);
            _showcase?.SetShowcaseOffsetX(showcaseX);
        }

        private void UpdateCharacterInfo(string id)
        {
            FighterProfile f = FighterCatalog.FindById(id);
            if (_charDetailTitle != null) _charDetailTitle.text = $"{f.Name}  —  {f.Codename}";
            if (_charDetailBody != null)
            {
                _charDetailBody.text =
                    $"Element: {f.Element.ToString().ToUpperInvariant()}\n" +
                    $"Speed: Walk {f.WalkSpeed:0.0}  |  Run {f.RunSpeed:0.0}  |  Sprint {f.SprintSpeed:0.0}\n\n" +
                    $"Special: {f.SpecialName} ({f.SpecialCost:0} Energy)\n" +
                    $"Defense: {f.ShieldName}\n" +
                    $"Ultimate: {f.UltimateName}";
            }
            if (_charConfirmBtn != null)
            {
                bool equipped = string.Equals(PlayerSessionState.SelectedFighterId, f.Id, StringComparison.OrdinalIgnoreCase);
                Text btnLabel = _charConfirmBtn.GetComponentInChildren<Text>();
                if (btnLabel != null) btnLabel.text = equipped ? "EQUIPPED" : $"EQUIP {f.Name}";
                _charConfirmBtn.interactable = !equipped;
            }
        }

        private void RefreshHomeBadge()
        {
            FighterProfile f = FighterCatalog.FindById(PlayerSessionState.SelectedFighterId);
            if (_homeHeroBadge != null)
            {
                _homeHeroBadge.text = $"FIGHTER: {f.Name}   |   CALLSIGN: {PlayerSessionState.Callsign}   |   {PlayerSessionState.Region}";
            }
        }

        private void RefreshLobbyView()
        {
            MultiplayerManager mp = MultiplayerManager.Instance;
            GameModeSelection mode = PlayerSessionState.SelectedMode == GameModeSelection.Online2v2
                ? GameModeSelection.Online2v2
                : GameModeSelection.Online1v1;
            if (_lobbyModeBadge != null)
            {
                _lobbyModeBadge.text = mp?.CurrentRoom != null
                    ? $"ROOM {mp.CurrentRoom.RoomCode}  ·  {(mode == GameModeSelection.Online2v2 ? "2V2" : "1V1")}"
                    : (mode == GameModeSelection.Online2v2 ? "MODE: ONLINE 2V2" : "MODE: ONLINE 1V1");
            }
            if (_lobbySlotsRoot != null)
            {
                MenuSubPanels.PopulateLobbySlots(_lobbySlotsRoot, mode, mp?.CurrentRoom?.Players, mp?.LocalUid);
            }
        }

        private void LaunchPracticeArena()
        {
            PlayerSessionState.SelectedMode = GameModeSelection.Practice;
            SceneManager.LoadScene("02_Arena");
        }

        private void ShowToast(string message)
        {
            if (_toastText != null) _toastText.text = message;
            _toastTimer = 2.6f;
        }

        private static void EnsureEventSystem()
        {
            if (FindFirstObjectByType<EventSystem>() != null) return;
            var es = new GameObject("EventSystem");
            es.AddComponent<EventSystem>();
            es.AddComponent<InputSystemUIInputModule>();
        }
    }

    internal sealed class ShowcaseDragRelay : MonoBehaviour, IDragHandler
    {
        public event Action<float> OnDragX;
        public void OnDrag(PointerEventData eventData) => OnDragX?.Invoke(eventData.delta.x);
    }
}
