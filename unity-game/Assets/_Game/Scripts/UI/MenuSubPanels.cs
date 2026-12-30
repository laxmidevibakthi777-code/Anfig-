using System;
using AnimeLegends.Characters;
using AnimeLegends.Core;
using AnimeLegends.Networking;
using UnityEngine;
using UnityEngine.UI;

namespace AnimeLegends.UI
{
    /// <summary>
    /// Modular sub-panel builders for MainMenuController:
    /// Mode Select (Practice / 1v1 / 2v2), Character Select, Lobby (1v1 / 2v2), Profile, and Settings.
    /// Keeps every UI file focused, clean, and strictly landscape-proportioned.
    /// </summary>
    public static class MenuSubPanels
    {
        public static GameObject BuildModeSelect(Transform parent, Action onBack, Action onPractice, Action<GameModeSelection> onSelectOnline)
        {
            var panel = UiFactory.CreateFullStretchPanel(parent, "ModeSelectPanel", UiFactory.BgDeep);
            AddHeader(panel.transform, "SELECT GAME MODE", "Choose offline 3D arena practice or online multiplayer modes", onBack);

            CreateModeCard(panel.transform, "CardPractice", "PRACTICE ARENA", "3D LOCAL  ·  READY",
                "Play immediately inside Sakura Sky Citadel with full touch controls, camera orbit, and fighter swapping.",
                UiFactory.Emerald, new Vector2(-500f, -40f), onPractice);

            CreateModeCard(panel.transform, "Card1v1", "ONLINE 1V1 DUEL", "WEBSOCKET  ·  LIVE SYNC",
                "Competitive 1v1 arena lobby connected to the authoritative Node.js WebSocket server.",
                UiFactory.Crimson, new Vector2(0f, -40f), () => onSelectOnline(GameModeSelection.Online1v1));

            CreateModeCard(panel.transform, "Card2v2", "ONLINE 2V2 CLASH", "TEAM MODE  ·  4 PLAYERS",
                "4-player team battle lobby (Team Blue vs Team Red) backed by TeamArenaMatchSim.",
                UiFactory.Cyan, new Vector2(500f, -40f), () => onSelectOnline(GameModeSelection.Online2v2));

            return panel;
        }

        public static GameObject BuildCharacterSelect(
            Transform parent,
            Action onBack,
            Action<string> onPreviewFighter,
            Action<string> onConfirmFighter,
            out Text detailTitle,
            out Text detailBody,
            out Button confirmBtn)
        {
            var panel = UiFactory.CreateFullStretchPanel(parent, "CharacterSelectPanel", new Color(0.01f, 0.025f, 0.06f, 0.36f));
            AddHeader(panel.transform, "CHARACTER SELECT", "Drag the 3D fighter on the right to rotate  ·  Select your legend", onBack);

            // Left info & selector card (leaves right side clear for the live 3D fighter!)
            var card = UiFactory.CreatePanel(panel.transform, "HeroInfoCard", UiFactory.CardBg,
                new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(64f, -36f), new Vector2(690f, 700f));

            detailTitle = UiFactory.CreateText(card.transform, "HeroTitle", "KAIRO", 46, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(36f, -26f), new Vector2(618f, 62f));

            detailBody = UiFactory.CreateText(card.transform, "HeroDetails", "", 24, FontStyle.Normal, Color.white,
                TextAnchor.UpperLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(36f, -104f), new Vector2(618f, 310f));

            float x = 36f;
            foreach (FighterProfile f in FighterCatalog.All)
            {
                string id = f.Id;
                UiFactory.CreateButton(card.transform, $"Pick_{f.Id}", f.Name, f.AccentColor, Color.white, 24,
                    new Vector2(0f, 0f), new Vector2(0f, 0f), new Vector2(x, 128f), new Vector2(196f, 76f),
                    () => onPreviewFighter(id));
                x += 211f;
            }

            confirmBtn = UiFactory.CreateButton(card.transform, "ConfirmFighterBtn", "EQUIP FIGHTER",
                UiFactory.Gold, new Color(0.06f, 0.05f, 0.04f, 1f), 28,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(0f, 28f), new Vector2(618f, 80f),
                () => onConfirmFighter(PlayerSessionState.SelectedFighterId));

            return panel;
        }

        public static GameObject BuildLobby(
            Transform parent,
            Action onBack,
            Action<GameModeSelection> onToggleMode,
            Action<string> onStatusAction,
            out Text modeBadge,
            out Text statusText,
            out Transform slotsRoot)
        {
            var panel = UiFactory.CreateFullStretchPanel(parent, "LobbyPanel", UiFactory.BgDeep);
            AddHeader(panel.transform, "MULTIPLAYER LOBBY", "Authoritative WebSocket rooms  ·  1v1 & 2v2 Matchmaking", onBack);

            var topBar = UiFactory.CreatePanel(panel.transform, "LobbyTopBar", UiFactory.CardBg,
                new Vector2(0.5f, 1f), new Vector2(0.5f, 1f), new Vector2(0.5f, 1f), new Vector2(0f, -162f), new Vector2(1680f, 92f));

            modeBadge = UiFactory.CreateText(topBar.transform, "ModeBadge", "MODE: ONLINE 1V1", 28, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(32f, 0f), new Vector2(420f, 60f));

            UiFactory.CreateButton(topBar.transform, "BtnMode1v1", "1V1", UiFactory.Crimson, Color.white, 24,
                new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(470f, 0f), new Vector2(150f, 58f),
                () => onToggleMode(GameModeSelection.Online1v1));

            UiFactory.CreateButton(topBar.transform, "BtnMode2v2", "2V2", UiFactory.Cyan, new Color(0.03f, 0.08f, 0.14f, 1f), 24,
                new Vector2(0f, 0.5f), new Vector2(0f, 0.5f), new Vector2(636f, 0f), new Vector2(150f, 58f),
                () => onToggleMode(GameModeSelection.Online2v2));

            UiFactory.CreateText(topBar.transform, "RegionLabel", $"REGION: {PlayerSessionState.Region}", 22, FontStyle.Bold, UiFactory.Muted,
                TextAnchor.MiddleRight, new Vector2(1f, 0.5f), new Vector2(1f, 0.5f), new Vector2(-316f, 0f), new Vector2(360f, 60f));

            var connectModal = BuildServerConnectModal(panel.transform, onStatusAction);

            UiFactory.CreateButton(topBar.transform, "BtnServerConnect", "SERVER & SIGN-IN", UiFactory.Gold, new Color(0.06f, 0.05f, 0.04f, 1f), 20,
                new Vector2(1f, 0.5f), new Vector2(1f, 0.5f), new Vector2(-24f, 0f), new Vector2(270f, 58f),
                () =>
                {
                    connectModal.transform.SetAsLastSibling();
                    connectModal.SetActive(true);
                });

            var slotsPanel = UiFactory.CreatePanel(panel.transform, "SlotsRoot", UiFactory.CardBg,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0f, -24f), new Vector2(1680f, 360f));
            slotsRoot = slotsPanel.transform;

            statusText = UiFactory.CreateText(panel.transform, "LobbyStatusText",
                "Tap SERVER & SIGN-IN to enter your wss:// backend URL and Firebase ID token.",
                23, FontStyle.Normal, UiFactory.Gold,
                TextAnchor.MiddleCenter, new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(0f, 152f), new Vector2(1680f, 56f));

            // Room code input & controls wired to real MultiplayerManager
            var codeInput = UiFactory.CreateInputField(panel.transform, "RoomCodeInput", "", "CODE", 6,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(-690f, 44f), new Vector2(220f, 76f));

            UiFactory.CreateButton(panel.transform, "BtnJoinRoom", "JOIN", UiFactory.CardAlt, Color.white, 23,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(-455f, 44f), new Vector2(180f, 76f), () =>
                {
                    if (string.IsNullOrWhiteSpace(codeInput.text))
                    {
                        onStatusAction("Enter a 6-character room code first.");
                        return;
                    }
                    MultiplayerManager mp = MultiplayerManager.EnsureInstance();
                    _ = mp.JoinRoomAsync(codeInput.text);
                    onStatusAction(mp.LastStatusMessage);
                });

            UiFactory.CreateButton(panel.transform, "BtnCreateRoom", "CREATE ROOM", UiFactory.Cyan, new Color(0.03f, 0.08f, 0.14f, 1f), 22,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(-210f, 44f), new Vector2(250f, 76f), () =>
                {
                    MultiplayerManager mp = MultiplayerManager.EnsureInstance();
                    _ = mp.CreateRoomAsync(PlayerSessionState.SelectedMode, isPrivate: false);
                    onStatusAction(mp.LastStatusMessage);
                });

            UiFactory.CreateButton(panel.transform, "BtnQuickMatch", "QUICK MATCH", UiFactory.Crimson, Color.white, 23,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(75f, 44f), new Vector2(260f, 76f), () =>
                {
                    MultiplayerManager mp = MultiplayerManager.EnsureInstance();
                    _ = mp.JoinMatchmakingAsync(PlayerSessionState.SelectedMode);
                    onStatusAction(mp.LastStatusMessage);
                });

            UiFactory.CreateButton(panel.transform, "BtnReady", "READY", UiFactory.Emerald, Color.white, 23,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(360f, 44f), new Vector2(210f, 76f), () =>
                {
                    MultiplayerManager mp = MultiplayerManager.EnsureInstance();
                    _ = mp.SetReadyAsync(true);
                    onStatusAction(mp.LastStatusMessage);
                });

            UiFactory.CreateButton(panel.transform, "BtnLeaveRoom", "LEAVE", UiFactory.CardAlt, Color.white, 23,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(610f, 44f), new Vector2(200f, 76f), () =>
                {
                    MultiplayerManager mp = MultiplayerManager.EnsureInstance();
                    _ = mp.LeaveRoomAsync();
                    onStatusAction(mp.LastStatusMessage);
                });

            return panel;
        }

        public static void PopulateLobbySlots(Transform slotsRoot, GameModeSelection mode, RoomPlayerDto[] livePlayers = null, string localUid = null)
        {
            for (int i = slotsRoot.childCount - 1; i >= 0; i--)
            {
                UnityEngine.Object.Destroy(slotsRoot.GetChild(i).gameObject);
            }

            int count = mode == GameModeSelection.Online2v2 ? 4 : 2;
            float width = count == 4 ? 378f : 740f;
            float gap = 30f;
            float totalWidth = count * width + (count - 1) * gap;
            float startX = -totalWidth * 0.5f + width * 0.5f;

            FighterProfile localHero = FighterCatalog.FindById(PlayerSessionState.SelectedFighterId);
            bool hasLiveRoom = livePlayers != null && livePlayers.Length > 0;

            for (int i = 0; i < count; i++)
            {
                int slotNum = i + 1;
                RoomPlayerDto player = null;
                if (hasLiveRoom)
                {
                    foreach (RoomPlayerDto p in livePlayers)
                    {
                        if (p != null && p.Slot == slotNum)
                        {
                            player = p;
                            break;
                        }
                    }
                }

                bool isLocal = hasLiveRoom
                    ? (player != null && !string.IsNullOrEmpty(localUid) && string.Equals(player.Uid, localUid, StringComparison.Ordinal))
                    : (i == 0);
                bool teamBlue = player != null ? player.Team == 1 : (count == 4 ? (i < 2) : (i == 0));
                Color border = isLocal ? UiFactory.Gold : (teamBlue ? UiFactory.Cyan : UiFactory.Crimson);

                var slot = UiFactory.CreatePanel(slotsRoot, $"Slot_{slotNum}", UiFactory.CardAlt,
                    new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f),
                    new Vector2(startX + i * (width + gap), 0f), new Vector2(width, 286f));

                UiFactory.CreatePanel(slot.transform, "AccentBar", border,
                    new Vector2(0f, 1f), new Vector2(1f, 1f), new Vector2(0.5f, 1f), Vector2.zero, new Vector2(0f, 10f));

                string teamText = count == 4 ? (teamBlue ? "TEAM BLUE" : "TEAM RED") : (slotNum == 1 ? "PLAYER 1" : "PLAYER 2");
                UiFactory.CreateText(slot.transform, "TeamLabel", teamText, 22, FontStyle.Bold, border,
                    TextAnchor.MiddleCenter, new Vector2(0.5f, 1f), new Vector2(0.5f, 1f), new Vector2(0f, -38f), new Vector2(width - 24f, 40f));

                string displayName = player != null
                    ? (string.IsNullOrWhiteSpace(player.Callsign) ? $"PLAYER {slotNum}" : player.Callsign)
                    : (isLocal ? PlayerSessionState.Callsign : "OPEN SLOT");

                UiFactory.CreateText(slot.transform, "PlayerName", displayName,
                    30, FontStyle.Bold, (player != null || isLocal) ? Color.white : UiFactory.Muted,
                    TextAnchor.MiddleCenter, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0f, 12f), new Vector2(width - 24f, 48f));

                string subInfo;
                if (player != null)
                {
                    FighterProfile hero = FighterCatalog.FindById(player.FighterId);
                    string readyState = !player.Connected ? "RECONNECTING" : (player.Ready ? "READY" : "WAITING");
                    subInfo = $"{hero.Name}  ·  {readyState}";
                }
                else
                {
                    subInfo = isLocal ? $"{localHero.Name}  ·  LOCAL" : "Waiting for online player";
                }

                UiFactory.CreateText(slot.transform, "SubInfo", subInfo,
                    22, FontStyle.Normal, player != null && player.Ready ? UiFactory.Emerald : UiFactory.Muted,
                    TextAnchor.MiddleCenter, new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(0f, 46f), new Vector2(width - 24f, 48f));
            }
        }

        public static GameObject BuildProfile(Transform parent, Action onBack, Action<string> onSavedNotice)
        {
            var panel = UiFactory.CreateFullStretchPanel(parent, "ProfilePanel", UiFactory.BgDeep);
            AddHeader(panel.transform, "PLAYER PROFILE", "Identity, region & device performance diagnostics", onBack);

            var card = UiFactory.CreatePanel(panel.transform, "ProfileCard", UiFactory.CardBg,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0f, -26f), new Vector2(1400f, 620f));

            UiFactory.CreateText(card.transform, "CallsignTitle", "FIGHTER CALLSIGN (MAX 18 ASCII CHARS)", 24, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -52f), new Vector2(760f, 40f));

            var nameInput = UiFactory.CreateInputField(card.transform, "CallsignInput", PlayerSessionState.Callsign, "StrikerZero", 18,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -104f), new Vector2(560f, 76f));

            UiFactory.CreateButton(card.transform, "SaveCallsignBtn", "SAVE", UiFactory.Emerald, Color.white, 24,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(640f, -104f), new Vector2(180f, 76f), () =>
                {
                    PlayerSessionState.Callsign = nameInput.text;
                    nameInput.text = PlayerSessionState.Callsign;
                    onSavedNotice($"Saved callsign: {PlayerSessionState.Callsign}");
                });

            UiFactory.CreateText(card.transform, "RegionTitle", "MATCHMAKING REGION", 24, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -220f), new Vector2(600f, 40f));

            float rx = 60f;
            foreach (string reg in PlayerSessionState.ValidRegions)
            {
                string captured = reg;
                UiFactory.CreateButton(card.transform, $"Reg_{reg}", reg.Replace('_', ' '), UiFactory.CardAlt, Color.white, 20,
                    new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(rx, -274f), new Vector2(226f, 68f), () =>
                    {
                        PlayerSessionState.Region = captured;
                        onSavedNotice($"Region set to {captured}");
                    });
                rx += 242f;
            }

            UiFactory.CreateText(card.transform, "StatsText",
                $"LOCAL RECORD\nMatches: {PlayerSessionState.MatchesPlayed}   |   Wins: {PlayerSessionState.Wins}   |   Losses: {PlayerSessionState.Losses}\n\n" +
                $"DEVICE DIAGNOSTICS\nGPU: {SystemInfo.graphicsDeviceName}\n" +
                $"Memory: {SystemInfo.systemMemorySize} MB   |   Unity {Application.unityVersion}   |   Screen: {Screen.width}x{Screen.height}",
                24, FontStyle.Normal, UiFactory.Muted,
                TextAnchor.UpperLeft, new Vector2(0f, 0f), new Vector2(0f, 0f), new Vector2(60f, 46f), new Vector2(1260f, 210f));

            return panel;
        }

        public static GameObject BuildSettings(Transform parent, Action onBack, Action<string> onChangedNotice)
        {
            var panel = UiFactory.CreateFullStretchPanel(parent, "SettingsPanel", UiFactory.BgDeep);
            AddHeader(panel.transform, "SETTINGS", "Graphics quality, frame rate, audio & camera sensitivity", onBack);

            var card = UiFactory.CreatePanel(panel.transform, "SettingsCard", UiFactory.CardBg,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0f, -26f), new Vector2(1420f, 660f));

            // Graphics preset
            UiFactory.CreateText(card.transform, "GfxLabel", "GRAPHICS PRESET (URP RENDER SCALE & SHADOWS)", 22, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -48f), new Vector2(720f, 38f));

            UiFactory.CreateButton(card.transform, "GfxLow", "LOW", UiFactory.CardAlt, Color.white, 22,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -96f), new Vector2(180f, 64f),
                () => { PlayerSessionState.GraphicsTier = GraphicsQualityTier.Low; onChangedNotice("Graphics set to LOW"); });
            UiFactory.CreateButton(card.transform, "GfxMed", "MEDIUM", UiFactory.CardAlt, Color.white, 22,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(256f, -96f), new Vector2(180f, 64f),
                () => { PlayerSessionState.GraphicsTier = GraphicsQualityTier.Medium; onChangedNotice("Graphics set to MEDIUM"); });
            UiFactory.CreateButton(card.transform, "GfxHigh", "HIGH", UiFactory.CardAlt, Color.white, 22,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(452f, -96f), new Vector2(180f, 64f),
                () => { PlayerSessionState.GraphicsTier = GraphicsQualityTier.High; onChangedNotice("Graphics set to HIGH"); });

            // FPS target
            UiFactory.CreateText(card.transform, "FpsLabel", "TARGET FRAME RATE", 22, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(780f, -48f), new Vector2(420f, 38f));
            UiFactory.CreateButton(card.transform, "Fps30", "30 FPS", UiFactory.CardAlt, Color.white, 22,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(780f, -96f), new Vector2(180f, 64f),
                () => { PlayerSessionState.TargetFps = 30; onChangedNotice("Target FPS: 30"); });
            UiFactory.CreateButton(card.transform, "Fps60", "60 FPS", UiFactory.CardAlt, Color.white, 22,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(976f, -96f), new Vector2(180f, 64f),
                () => { PlayerSessionState.TargetFps = 60; onChangedNotice("Target FPS: 60"); });

            // Sliders
            UiFactory.CreateText(card.transform, "MasterVolLabel", "MASTER VOLUME", 22, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -210f), new Vector2(480f, 38f));
            UiFactory.CreateSlider(card.transform, "MasterVolSlider", 0f, 1f, PlayerSessionState.MasterVolume, UiFactory.Emerald,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -256f), new Vector2(560f, 48f),
                v => PlayerSessionState.MasterVolume = v);

            UiFactory.CreateText(card.transform, "SfxVolLabel", "COMBAT SFX VOLUME", 22, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -330f), new Vector2(480f, 38f));
            UiFactory.CreateSlider(card.transform, "SfxVolSlider", 0f, 1f, PlayerSessionState.SfxVolume, UiFactory.Cyan,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(60f, -376f), new Vector2(560f, 48f),
                v => PlayerSessionState.SfxVolume = v);

            UiFactory.CreateText(card.transform, "CamSensLabel", "CAMERA ORBIT SENSITIVITY", 22, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(780f, -210f), new Vector2(540f, 38f));
            UiFactory.CreateSlider(card.transform, "CamSensSlider", 0.10f, 0.50f, PlayerSessionState.CameraSensitivity, UiFactory.Crimson,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(780f, -256f), new Vector2(560f, 48f),
                v => PlayerSessionState.CameraSensitivity = v);

            // Show FPS toggle button & reset
            Button toggleFpsBtn = null;
            toggleFpsBtn = UiFactory.CreateButton(card.transform, "ToggleFpsBtn", $"SHOW FPS HUD: {(PlayerSessionState.ShowFps ? "ON" : "OFF")}",
                UiFactory.CardAlt, Color.white, 22,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(780f, -360f), new Vector2(360f, 68f),
                () =>
                {
                    PlayerSessionState.ShowFps = !PlayerSessionState.ShowFps;
                    Text lbl = toggleFpsBtn?.GetComponentInChildren<Text>();
                    if (lbl != null) lbl.text = $"SHOW FPS HUD: {(PlayerSessionState.ShowFps ? "ON" : "OFF")}";
                    onChangedNotice($"FPS overlay {(PlayerSessionState.ShowFps ? "ON" : "OFF")}");
                });

            UiFactory.CreateButton(card.transform, "ResetSettingsBtn", "RESET DEFAULTS",
                UiFactory.Crimson, Color.white, 24,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(0f, 42f), new Vector2(360f, 74f),
                () =>
                {
                    PlayerSessionState.ResetSettingsToDefaults();
                    onChangedNotice("Settings reset to defaults.");
                });

            return panel;
        }

        private static void AddHeader(Transform parent, string title, string subtitle, Action onBack)
        {
            UiFactory.CreateButton(parent, "BackBtn", "BACK", UiFactory.CardAlt, Color.white, 24,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(44f, -36f), new Vector2(160f, 68f), onBack);

            UiFactory.CreateText(parent, "HeaderTitle", title, 40, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(236f, -30f), new Vector2(960f, 52f));

            UiFactory.CreateText(parent, "HeaderSub", subtitle, 22, FontStyle.Normal, UiFactory.Muted,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(236f, -84f), new Vector2(1200f, 38f));
        }

        private static void CreateModeCard(
            Transform parent,
            string name,
            string title,
            string badge,
            string desc,
            Color accent,
            Vector2 pos,
            Action onClick)
        {
            var card = UiFactory.CreatePanel(parent, name, UiFactory.CardBg,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), pos, new Vector2(450f, 470f));

            UiFactory.CreatePanel(card.transform, "AccentTop", accent,
                new Vector2(0f, 1f), new Vector2(1f, 1f), new Vector2(0.5f, 1f), Vector2.zero, new Vector2(0f, 12f));

            UiFactory.CreateText(card.transform, "Badge", badge, 20, FontStyle.Bold, accent,
                TextAnchor.MiddleCenter, new Vector2(0.5f, 1f), new Vector2(0.5f, 1f), new Vector2(0f, -44f), new Vector2(400f, 36f));

            UiFactory.CreateText(card.transform, "Title", title, 34, FontStyle.Bold, Color.white,
                TextAnchor.MiddleCenter, new Vector2(0.5f, 1f), new Vector2(0.5f, 1f), new Vector2(0f, -104f), new Vector2(400f, 60f));

            UiFactory.CreateText(card.transform, "Desc", desc, 23, FontStyle.Normal, UiFactory.Muted,
                TextAnchor.UpperCenter, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0f, -16f), new Vector2(380f, 160f));

            UiFactory.CreateButton(card.transform, "SelectBtn", "SELECT", accent, Color.white, 26,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(0f, 34f), new Vector2(360f, 76f), onClick);
        }

        private static GameObject BuildServerConnectModal(Transform parent, Action<string> onStatusAction)
        {
            var modal = UiFactory.CreateFullStretchPanel(parent, "ServerConnectModal", new Color(0.01f, 0.02f, 0.06f, 0.88f));
            var card = UiFactory.CreatePanel(modal.transform, "ConnectCard", UiFactory.CardBg,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(1080f, 560f));

            UiFactory.CreateText(card.transform, "ModalTitle", "SERVER & FIREBASE SIGN-IN", 34, FontStyle.Bold, UiFactory.Gold,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(48f, -34f), new Vector2(960f, 48f));

            UiFactory.CreateText(card.transform, "WsLabel", "MULTIPLAYER WEBSOCKET URL (wss://...)", 21, FontStyle.Bold, UiFactory.Muted,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(48f, -104f), new Vector2(980f, 34f));

            string initialUrl = !string.IsNullOrEmpty(PlayerSessionState.ServerUrlOverride)
                ? PlayerSessionState.ServerUrlOverride
                : (MultiplayerManager.Instance != null && MultiplayerManager.Instance.IsConfigured
                    ? MultiplayerManager.Instance.ConfiguredWsUrl
                    : string.Empty);

            var urlInput = UiFactory.CreateInputField(card.transform, "ServerUrlInput", initialUrl,
                "wss://your-server.example.com", 256,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(48f, -144f), new Vector2(984f, 70f));

            UiFactory.CreateText(card.transform, "TokenLabel", "FIREBASE ID TOKEN (FROM REAL AUTH SESSION)", 21, FontStyle.Bold, UiFactory.Muted,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(48f, -242f), new Vector2(980f, 34f));

            var tokenInput = UiFactory.CreateInputField(card.transform, "IdTokenInput", string.Empty,
                "Paste Firebase ID token (not saved to disk)", 2048,
                new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(48f, -282f), new Vector2(984f, 70f));
            tokenInput.contentType = InputField.ContentType.Password;

            UiFactory.CreateText(card.transform, "ModalHint",
                "Server URL persists locally. Tokens stay in memory only and are verified by the Node.js backend.",
                19, FontStyle.Italic, UiFactory.Muted,
                TextAnchor.MiddleLeft, new Vector2(0f, 1f), new Vector2(0f, 1f), new Vector2(48f, -370f), new Vector2(984f, 40f));

            UiFactory.CreateButton(card.transform, "BtnConnectNow", "CONNECT", UiFactory.Emerald, Color.white, 24,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(-280f, 38f), new Vector2(260f, 74f), () =>
                {
                    MultiplayerManager mp = MultiplayerManager.EnsureInstance();
                    if (!mp.SetServerUrlOverride(urlInput.text))
                    {
                        onStatusAction(mp.LastStatusMessage);
                        return;
                    }
                    if (string.IsNullOrWhiteSpace(tokenInput.text))
                    {
                        onStatusAction("Enter a valid Firebase ID token to authenticate.");
                        return;
                    }
                    _ = mp.ConnectAndAuthenticateAsync(tokenInput.text.Trim());
                    onStatusAction(mp.LastStatusMessage);
                    modal.SetActive(false);
                });

            UiFactory.CreateButton(card.transform, "BtnDisconnectNow", "DISCONNECT", UiFactory.Crimson, Color.white, 24,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(0f, 38f), new Vector2(260f, 74f), () =>
                {
                    MultiplayerManager mp = MultiplayerManager.EnsureInstance();
                    _ = mp.DisconnectAsync();
                    onStatusAction("Disconnected.");
                    modal.SetActive(false);
                });

            UiFactory.CreateButton(card.transform, "BtnCloseModal", "CLOSE", UiFactory.CardAlt, Color.white, 24,
                new Vector2(0.5f, 0f), new Vector2(0.5f, 0f), new Vector2(280f, 38f), new Vector2(260f, 74f),
                () => modal.SetActive(false));

            modal.SetActive(false);
            return modal;
        }
    }
}
