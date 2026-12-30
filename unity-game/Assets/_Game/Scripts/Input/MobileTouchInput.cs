using System;
using AnimeLegends.Arena;
using AnimeLegends.Audio;
using AnimeLegends.Core;
using AnimeLegends.Gameplay;
using AnimeLegends.Networking;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.InputSystem;
using UnityEngine.InputSystem.UI;
using UnityEngine.SceneManagement;
using UnityEngine.UI;

namespace AnimeLegends.InputUI
{
    /// <summary>
    /// Full landscape combat HUD & touch controls for 02_Arena (both Practice and Online 1v1/2v2):
    /// - Left virtual thumbstick & right camera orbit drag zone
    /// - Action buttons (Attack, Special, Jump, Dash, Hold Guard)
    /// - Player/Rival HP bars, Energy, 99s Timer, 2v2 Team strip, Combo, Zone, FPS
    /// - Countdown / Hit callout banner, Results/Rematch overlay & Android back button
    /// </summary>
    public sealed class MobileTouchInput : MonoBehaviour, IFighterInputSource
    {
        public Vector2 MoveAxis { get; private set; }
        public bool IsBlocking => _touchBlocking || _kbBlocking;

        public event Action OnSwitchFighterClicked;

        private bool _touchBlocking;
        private bool _kbBlocking;
        private bool _jumpQueued;
        private bool _attackQueued;
        private bool _specialQueued;
        private bool _dodgeQueued;

        private ThirdPersonCameraRig _cameraRig;
        private LocalFighterController _fighter;
        private LocalFighterController _opponent;
        private CombatMatchManager _matchManager;
        private OnlineArenaController _onlineController;

        private RectTransform _stickKnob;
        private Text _zoneText;
        private Text _teamStripText;
        private GameObject _teamStripCard;
        private Text _fighterText;
        private Text _opponentText;
        private Text _stateText;
        private Text _timerText;
        private Text _comboText;
        private Text _calloutText;
        private Text _fpsText;
        private Image _hpFill;
        private Image _opponentHpFill;
        private Image _energyFill;

        private GameObject _resultsOverlay;
        private Text _resultsTitle;
        private Text _resultsReason;
        private Text _resultsStats;

        private float _fpsSmoothed = 60f;
        private float _hudRefreshTimer;
        private float _calloutTimer;

        public void Bind(
            LocalFighterController fighter,
            ThirdPersonCameraRig cameraRig,
            LocalFighterController opponent,
            CombatMatchManager matchManager)
        {
            _fighter = fighter;
            _cameraRig = cameraRig;
            _opponent = opponent;
            _matchManager = matchManager;

            if (_matchManager != null)
            {
                _matchManager.OnCombatCallout += ShowCallout;
                _matchManager.OnMatchFinished += ShowResults;
            }

            EnsureEventSystem();
            BuildHudCanvas();
        }

        public void BindOnline(OnlineArenaController onlineController, ThirdPersonCameraRig cameraRig)
        {
            _onlineController = onlineController;
            _cameraRig = cameraRig;

            if (_onlineController != null)
            {
                _onlineController.OnCombatCallout += ShowCallout;
                _onlineController.OnMatchFinished += ShowResults;
            }

            EnsureEventSystem();
            BuildHudCanvas();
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

        private void ShowCallout(string text, Color color)
        {
            if (_calloutText == null) return;
            _calloutText.text = text;
            _calloutText.color = color;
            _calloutTimer = 0.85f;
        }

        private void ShowResults(MatchResultData data)
        {
            if (_resultsOverlay == null) return;
            _resultsTitle.text = data.IsDraw ? "DRAW" : (data.PlayerWon ? "VICTORY" : "DEFEAT");
            _resultsTitle.color = data.IsDraw ? Color.white : (data.PlayerWon ? new Color(0.98f, 0.80f, 0.30f, 1f) : new Color(0.96f, 0.34f, 0.28f, 1f));
            _resultsReason.text = data.Reason;
            _resultsStats.text =
                $"Duration: {data.DurationSec:0.0}s   |   Max Combo: {data.MaxCombo}\n" +
                $"Damage Dealt: {data.DamageDealt}\n" +
                $"Your HP: {Mathf.RoundToInt(data.PlayerHp)}   |   Rival HP: {Mathf.RoundToInt(data.OpponentHp)}";
            _resultsOverlay.SetActive(true);
        }

        private void ReturnToMainMenu()
        {
            if (_onlineController != null && MultiplayerManager.Instance != null)
            {
                _ = MultiplayerManager.Instance.LeaveRoomAsync();
            }
            SceneManager.LoadScene("01_MainMenu");
        }

        private void Update()
        {
            ReadKeyboardFallback();
            UpdateHudTelemetry();
        }

        private void ReadKeyboardFallback()
        {
            Keyboard kb = Keyboard.current;
            if (kb == null)
            {
                _kbBlocking = false;
                return;
            }

            // Android hardware Back key maps to Escape in Unity Input System
            if (kb.escapeKey.wasPressedThisFrame)
            {
                ReturnToMainMenu();
                return;
            }

            float kx = 0f, ky = 0f;
            if (kb.aKey.isPressed || kb.leftArrowKey.isPressed) kx -= 1f;
            if (kb.dKey.isPressed || kb.rightArrowKey.isPressed) kx += 1f;
            if (kb.sKey.isPressed || kb.downArrowKey.isPressed) ky -= 1f;
            if (kb.wKey.isPressed || kb.upArrowKey.isPressed) ky += 1f;

            if (Mathf.Abs(kx) > 0.01f || Mathf.Abs(ky) > 0.01f)
            {
                MoveAxis = new Vector2(kx, ky).normalized;
            }
            if (kb.spaceKey.wasPressedThisFrame) _jumpQueued = true;
            if (kb.jKey.wasPressedThisFrame) _attackQueued = true;
            if (kb.kKey.wasPressedThisFrame) _specialQueued = true;
            if (kb.lKey.wasPressedThisFrame) _dodgeQueued = true;
            _kbBlocking = kb.leftShiftKey.isPressed;
        }

        private void UpdateHudTelemetry()
        {
            float instantFps = Time.unscaledDeltaTime > 0.0001f ? 1f / Time.unscaledDeltaTime : 60f;
            _fpsSmoothed = Mathf.Lerp(_fpsSmoothed, instantFps, 0.08f);

            if (_calloutTimer > 0f)
            {
                _calloutTimer -= Time.unscaledDeltaTime;
                if (_calloutTimer <= 0f && _calloutText != null) _calloutText.text = string.Empty;
            }

            _hudRefreshTimer += Time.unscaledDeltaTime;
            if (_hudRefreshTimer < 0.07f) return;
            _hudRefreshTimer = 0f;

            if (_fpsText != null) _fpsText.text = $"{Mathf.RoundToInt(_fpsSmoothed)} FPS";

            if (_onlineController != null)
            {
                UpdateOnlineTelemetry();
                return;
            }

            if (_fighter != null)
            {
                if (_hpFill != null) _hpFill.fillAmount = Mathf.Clamp01(_fighter.Health / _fighter.MaxHealth);
                if (_energyFill != null) _energyFill.fillAmount = Mathf.Clamp01(_fighter.Energy / _fighter.MaxEnergy);
                if (_zoneText != null) _zoneText.text = ArenaCollisionWorld.ZoneLabel(_fighter.CurrentZone);
                if (_stateText != null) _stateText.text = _fighter.ActiveStateLabel;
                if (_fighterText != null && _fighter.Profile != null) _fighterText.text = _fighter.Profile.Name;
            }

            if (_opponent != null)
            {
                if (_opponentHpFill != null) _opponentHpFill.fillAmount = Mathf.Clamp01(_opponent.Health / _opponent.MaxHealth);
                if (_opponentText != null && _opponent.Profile != null) _opponentText.text = _opponent.Profile.Name;
            }

            if (_matchManager != null)
            {
                if (_timerText != null) _timerText.text = Mathf.CeilToInt(_matchManager.RoundTimeRemaining).ToString();
                if (_comboText != null) _comboText.text = _matchManager.ComboCount >= 2 ? $"{_matchManager.ComboCount} HIT COMBO" : string.Empty;
                if (_matchManager.Phase == MatchPhase.Countdown && _calloutText != null)
                {
                    int c = Mathf.Max(1, Mathf.CeilToInt(_matchManager.CountdownRemaining));
                    _calloutText.text = c.ToString();
                    _calloutText.color = new Color(0.98f, 0.82f, 0.34f, 1f);
                }
            }
        }

        private void UpdateOnlineTelemetry()
        {
            RemoteFighterAvatar me = _onlineController.LocalAvatar;
            RemoteFighterAvatar rival = _onlineController.PrimaryOpponentAvatar;
            if (me != null)
            {
                if (_hpFill != null) _hpFill.fillAmount = Mathf.Clamp01(me.Health / me.MaxHealth);
                if (_energyFill != null) _energyFill.fillAmount = Mathf.Clamp01(me.Energy / me.MaxEnergy);
                if (_zoneText != null) _zoneText.text = ArenaCollisionWorld.ZoneLabel(me.CurrentZone);
                if (_stateText != null) _stateText.text = me.ActiveStateLabel;
                if (_fighterText != null) _fighterText.text = me.Callsign;
                if (_comboText != null) _comboText.text = me.ComboCount >= 2 ? $"{me.ComboCount} HIT COMBO" : string.Empty;
            }
            if (rival != null)
            {
                if (_opponentHpFill != null) _opponentHpFill.fillAmount = Mathf.Clamp01(rival.Health / rival.MaxHealth);
                if (_opponentText != null) _opponentText.text = rival.Callsign;
            }
            if (_timerText != null) _timerText.text = Mathf.CeilToInt(_onlineController.RoundTimeRemaining).ToString();
            if (_teamStripCard != null && _teamStripText != null)
            {
                bool show2v2 = _onlineController.Is2v2;
                _teamStripCard.SetActive(show2v2);
                if (show2v2) _teamStripText.text = _onlineController.GetTeamStatusSummary();
            }
        }

        private static void EnsureEventSystem()
        {
            if (FindFirstObjectByType<EventSystem>() != null) return;
            var es = new GameObject("EventSystem");
            es.AddComponent<EventSystem>();
            es.AddComponent<InputSystemUIInputModule>();
        }

        private void BuildHudCanvas()
        {
            Font font = Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");

            var canvasGo = new GameObject("ArenaHudCanvas");
            canvasGo.transform.SetParent(transform, false);
            var canvas = canvasGo.AddComponent<Canvas>();
            canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            var scaler = canvasGo.AddComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(1920, 1080);
            scaler.matchWidthOrHeight = 0.5f;
            canvasGo.AddComponent<GraphicRaycaster>();

            // Camera orbit drag layer behind controls (right 65%)
            var dragGo = new GameObject("CameraOrbitZone");
            dragGo.transform.SetParent(canvasGo.transform, false);
            var dragImg = dragGo.AddComponent<Image>();
            dragImg.color = new Color(0, 0, 0, 0);
            var dragRect = dragGo.GetComponent<RectTransform>();
            dragRect.anchorMin = new Vector2(0.35f, 0f);
            dragRect.anchorMax = Vector2.one;
            dragRect.offsetMin = Vector2.zero;
            dragRect.offsetMax = Vector2.zero;
            dragGo.AddComponent<PointerDragRelay>().OnDragDelta +=
                delta => _cameraRig?.AddOrbitDelta(delta, PlayerSessionState.CameraSensitivity);

            // Top-left PLAYER HP & ENERGY card
            var p1Card = CombatHudWidgets.CreatePanel(canvasGo.transform, "P1Card", new Color(0.03f, 0.06f, 0.12f, 0.76f),
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(28f, -22f), new Vector2(540f, 118f));
            _fighterText = CombatHudWidgets.CreateLabel(p1Card.transform, "FighterName", "KAIRO", font, 28, FontStyle.Bold,
                new Color(0.98f, 0.82f, 0.36f, 1f), new Vector2(20f, -10f), new Vector2(280f, 36f), TextAnchor.MiddleLeft);
            _stateText = CombatHudWidgets.CreateLabel(p1Card.transform, "StateLabel", "IDLE", font, 18, FontStyle.Bold,
                new Color(0.76f, 0.88f, 1f, 0.9f), new Vector2(320f, -10f), new Vector2(198f, 36f), TextAnchor.MiddleRight);
            _hpFill = CombatHudWidgets.CreateBar(p1Card.transform, "P1HpBar", new Color(0.24f, 0.86f, 0.48f, 1f),
                new Vector2(20f, -54f), new Vector2(500f, 20f));
            _energyFill = CombatHudWidgets.CreateBar(p1Card.transform, "P1EnergyBar", new Color(0.22f, 0.68f, 1.0f, 1f),
                new Vector2(20f, -84f), new Vector2(400f, 12f));

            // Top-center TIMER + ZONE + optional 2v2 TEAM STRIP
            var timerCard = CombatHudWidgets.CreatePanel(canvasGo.transform, "TimerCard", new Color(0.03f, 0.06f, 0.12f, 0.82f),
                new Vector2(0.5f, 1f), new Vector2(0.5f, 1f), new Vector2(0f, -18f), new Vector2(160f, 88f));
            _timerText = CombatHudWidgets.CreateCenteredLabel(timerCard.transform, "TimerText", "99", font, 48, FontStyle.Bold, Color.white, new Vector2(140f, 64f));

            var zoneCard = CombatHudWidgets.CreatePanel(canvasGo.transform, "ZoneCard", new Color(0.03f, 0.06f, 0.12f, 0.58f),
                new Vector2(0.5f, 1f), new Vector2(0.5f, 1f), new Vector2(0f, -114f), new Vector2(340f, 36f));
            _zoneText = CombatHudWidgets.CreateCenteredLabel(zoneCard.transform, "ZoneLabel", "CENTRAL PLAZA", font, 18, FontStyle.Bold,
                new Color(0.84f, 0.90f, 1f, 0.95f), new Vector2(320f, 32f));

            _teamStripCard = CombatHudWidgets.CreatePanel(canvasGo.transform, "TeamStripCard", new Color(0.03f, 0.06f, 0.14f, 0.72f),
                new Vector2(0.5f, 1f), new Vector2(0.5f, 1f), new Vector2(0f, -156f), new Vector2(440f, 34f));
            _teamStripText = CombatHudWidgets.CreateCenteredLabel(_teamStripCard.transform, "TeamStripText", "", font, 16, FontStyle.Bold,
                new Color(0.98f, 0.84f, 0.42f, 1f), new Vector2(420f, 30f));
            _teamStripCard.SetActive(false);

            // Top-right OPPONENT HP card
            var p2Card = CombatHudWidgets.CreatePanel(canvasGo.transform, "P2Card", new Color(0.03f, 0.06f, 0.12f, 0.76f),
                new Vector2(1f, 1f), new Vector2(1f, 1f), new Vector2(-28f, -22f), new Vector2(540f, 86f));
            _opponentText = CombatHudWidgets.CreateLabel(p2Card.transform, "RivalName", "RYUJIN", font, 28, FontStyle.Bold,
                new Color(0.98f, 0.42f, 0.34f, 1f), new Vector2(20f, -8f), new Vector2(320f, 36f), TextAnchor.MiddleLeft);
            _opponentHpFill = CombatHudWidgets.CreateBar(p2Card.transform, "P2HpBar", new Color(0.94f, 0.30f, 0.24f, 1f),
                new Vector2(20f, -50f), new Vector2(500f, 20f));

            // Compact top-right utility row below Rival HP
            var fpsPanel = CombatHudWidgets.CreatePanel(canvasGo.transform, "FpsPanel", new Color(0.03f, 0.06f, 0.12f, 0.65f),
                new Vector2(1f, 1f), new Vector2(1f, 1f), new Vector2(-28f, -118f), new Vector2(126f, 44f));
            fpsPanel.SetActive(PlayerSessionState.ShowFps);
            _fpsText = CombatHudWidgets.CreateCenteredLabel(fpsPanel.transform, "FpsText", "60 FPS", font, 18, FontStyle.Bold,
                new Color(0.58f, 0.96f, 0.72f, 1f), new Vector2(116f, 38f));

            if (_onlineController == null)
            {
                CombatHudWidgets.CreateActionButton(canvasGo.transform, "SwitchFighterBtn", "HERO", font,
                    new Vector2(1f, 1f), new Vector2(-168f, -118f), new Vector2(118f, 48f),
                    new Color(0.24f, 0.34f, 0.64f, 0.85f), () =>
                    {
                        CombatSfxPlayer.EnsureInstance().PlayUiClick();
                        OnSwitchFighterClicked?.Invoke();
                    }, null);
            }

            CombatHudWidgets.CreateActionButton(canvasGo.transform, "MenuReturnBtn", "MENU", font,
                new Vector2(1f, 1f), new Vector2(_onlineController == null ? -300f : -168f, -118f), new Vector2(118f, 48f),
                new Color(0.18f, 0.22f, 0.34f, 0.88f), ReturnToMainMenu, null);

            // Combo badge + center callout banner
            _comboText = CombatHudWidgets.CreateLabel(canvasGo.transform, "ComboText", "", font, 34, FontStyle.Bold,
                new Color(0.98f, 0.78f, 0.30f, 1f), new Vector2(36f, -158f), new Vector2(360f, 48f), TextAnchor.MiddleLeft);

            _calloutText = CombatHudWidgets.CreateCenteredLabel(canvasGo.transform, "CalloutText", "", font, 66, FontStyle.Bold,
                Color.white, new Vector2(960f, 120f));
            _calloutText.GetComponent<RectTransform>().anchoredPosition = new Vector2(0f, 140f);

            // Bottom-left virtual joystick
            var stickBase = CombatHudWidgets.CreatePanel(canvasGo.transform, "VirtualJoystickBase", new Color(1f, 1f, 1f, 0.14f),
                new Vector2(0f, 0f), new Vector2(0f, 0f), new Vector2(96f, 84f), new Vector2(248f, 248f));
            var knobGo = new GameObject("StickKnob");
            knobGo.transform.SetParent(stickBase.transform, false);
            knobGo.AddComponent<Image>().color = new Color(0.98f, 0.74f, 0.30f, 0.85f);
            _stickKnob = knobGo.GetComponent<RectTransform>();
            _stickKnob.anchorMin = new Vector2(0.5f, 0.5f);
            _stickKnob.anchorMax = new Vector2(0.5f, 0.5f);
            _stickKnob.pivot = new Vector2(0.5f, 0.5f);
            _stickKnob.sizeDelta = new Vector2(96f, 96f);

            var stickRelay = stickBase.AddComponent<JoystickRelay>();
            stickRelay.MaxRadius = 86f;
            stickRelay.OnAxisChanged += axis =>
            {
                MoveAxis = axis;
                if (_stickKnob != null) _stickKnob.anchoredPosition = axis * 86f;
            };

            // Bottom-right combat action buttons
            CombatHudWidgets.CreateActionButton(canvasGo.transform, "BtnAttack", "ATK", font,
                new Vector2(1f, 0f), new Vector2(-92f, 94f), new Vector2(154f, 154f),
                new Color(0.92f, 0.28f, 0.20f, 0.88f), () => _attackQueued = true, null);
            CombatHudWidgets.CreateActionButton(canvasGo.transform, "BtnSpecial", "SPEC", font,
                new Vector2(1f, 0f), new Vector2(-270f, 156f), new Vector2(126f, 126f),
                new Color(0.95f, 0.62f, 0.14f, 0.88f), () => _specialQueued = true, null);
            CombatHudWidgets.CreateActionButton(canvasGo.transform, "BtnJump", "JUMP", font,
                new Vector2(1f, 0f), new Vector2(-118f, 276f), new Vector2(118f, 118f),
                new Color(0.18f, 0.62f, 0.94f, 0.86f), () =>
                {
                    _jumpQueued = true;
                    CombatSfxPlayer.EnsureInstance().PlayJump();
                }, null);
            CombatHudWidgets.CreateActionButton(canvasGo.transform, "BtnDodge", "DASH", font,
                new Vector2(1f, 0f), new Vector2(-296f, 54f), new Vector2(112f, 96f),
                new Color(0.22f, 0.78f, 0.62f, 0.86f), () =>
                {
                    _dodgeQueued = true;
                    CombatSfxPlayer.EnsureInstance().PlaySwing();
                }, null);
            CombatHudWidgets.CreateActionButton(canvasGo.transform, "BtnGuard", "GUARD", font,
                new Vector2(1f, 0f), new Vector2(-426f, 54f), new Vector2(118f, 96f),
                new Color(0.46f, 0.48f, 0.86f, 0.86f), () => _touchBlocking = true, () => _touchBlocking = false);

            BuildResultsOverlay(canvasGo.transform, font);
        }

        private void BuildResultsOverlay(Transform parent, Font font)
        {
            _resultsOverlay = new GameObject("ResultsOverlay");
            _resultsOverlay.transform.SetParent(parent, false);
            _resultsOverlay.AddComponent<Image>().color = new Color(0.01f, 0.02f, 0.06f, 0.84f);
            var br = _resultsOverlay.GetComponent<RectTransform>();
            br.anchorMin = Vector2.zero;
            br.anchorMax = Vector2.one;
            br.offsetMin = Vector2.zero;
            br.offsetMax = Vector2.zero;

            var card = CombatHudWidgets.CreatePanel(_resultsOverlay.transform, "ResultsCard", new Color(0.05f, 0.09f, 0.18f, 0.96f),
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(780f, 470f));

            _resultsTitle = CombatHudWidgets.CreateCenteredLabel(card.transform, "ResultsTitle", "VICTORY", font, 62, FontStyle.Bold,
                new Color(0.98f, 0.80f, 0.30f, 1f), new Vector2(680f, 84f));
            _resultsTitle.GetComponent<RectTransform>().anchoredPosition = new Vector2(0f, 146f);

            _resultsReason = CombatHudWidgets.CreateCenteredLabel(card.transform, "ResultsReason", "K.O.", font, 28, FontStyle.Bold,
                new Color(0.76f, 0.86f, 1f, 1f), new Vector2(560f, 44f));
            _resultsReason.GetComponent<RectTransform>().anchoredPosition = new Vector2(0f, 78f);

            _resultsStats = CombatHudWidgets.CreateCenteredLabel(card.transform, "ResultsStats", "", font, 26, FontStyle.Normal,
                Color.white, new Vector2(680f, 150f));
            _resultsStats.GetComponent<RectTransform>().anchoredPosition = new Vector2(0f, -12f);

            CombatHudWidgets.CreateActionButton(card.transform, "BtnRematch", "REMATCH", font,
                new Vector2(0.5f, 0f), new Vector2(-170f, 36f), new Vector2(280f, 76f),
                new Color(0.92f, 0.28f, 0.20f, 0.95f), () =>
                {
                    if (_onlineController != null && MultiplayerManager.Instance != null)
                    {
                        _ = MultiplayerManager.Instance.RequestRematchAsync();
                        ShowCallout("REMATCH REQUESTED", new Color(0.98f, 0.80f, 0.30f, 1f));
                    }
                    else
                    {
                        _resultsOverlay.SetActive(false);
                        _matchManager?.ResetMatch();
                    }
                }, null);

            CombatHudWidgets.CreateActionButton(card.transform, "BtnResultsMenu", "MAIN MENU", font,
                new Vector2(0.5f, 0f), new Vector2(170f, 36f), new Vector2(280f, 76f),
                new Color(0.20f, 0.30f, 0.48f, 0.95f), ReturnToMainMenu, null);

            _resultsOverlay.SetActive(false);
        }
    }
}
