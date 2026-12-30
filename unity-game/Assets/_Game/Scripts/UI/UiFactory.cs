using System;
using UnityEngine;
using UnityEngine.UI;

namespace AnimeLegends.UI
{
    /// <summary>
    /// Shared programmatic uGUI builder for consistent landscape anime UI styling
    /// (dark sapphire translucent cards, warm gold & crimson accents, touch-sized buttons).
    /// </summary>
    public static class UiFactory
    {
        public static readonly Color BgDeep = new Color(0.015f, 0.035f, 0.085f, 0.92f);
        public static readonly Color CardBg = new Color(0.04f, 0.08f, 0.16f, 0.84f);
        public static readonly Color CardAlt = new Color(0.08f, 0.13f, 0.24f, 0.88f);
        public static readonly Color Gold = new Color(0.98f, 0.78f, 0.32f, 1f);
        public static readonly Color Crimson = new Color(0.92f, 0.28f, 0.20f, 1f);
        public static readonly Color Cyan = new Color(0.24f, 0.76f, 0.98f, 1f);
        public static readonly Color Emerald = new Color(0.20f, 0.80f, 0.50f, 1f);
        public static readonly Color Muted = new Color(0.72f, 0.80f, 0.92f, 0.90f);

        public static Font DefaultFont() => Resources.GetBuiltinResource<Font>("LegacyRuntime.ttf");

        public static Canvas CreateOverlayCanvas(Transform parent, string name, int sortingOrder = 0)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var canvas = go.AddComponent<Canvas>();
            canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            canvas.sortingOrder = sortingOrder;
            var scaler = go.AddComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(1920f, 1080f);
            scaler.matchWidthOrHeight = 0.5f;
            go.AddComponent<GraphicRaycaster>();
            return canvas;
        }

        public static GameObject CreatePanel(
            Transform parent,
            string name,
            Color color,
            Vector2 anchorMin,
            Vector2 anchorMax,
            Vector2 pivot,
            Vector2 anchoredPos,
            Vector2 sizeDelta)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.color = color;
            var r = go.GetComponent<RectTransform>();
            r.anchorMin = anchorMin;
            r.anchorMax = anchorMax;
            r.pivot = pivot;
            r.anchoredPosition = anchoredPos;
            r.sizeDelta = sizeDelta;
            return go;
        }

        public static GameObject CreateFullStretchPanel(Transform parent, string name, Color color)
        {
            var go = CreatePanel(parent, name, color, Vector2.zero, Vector2.one, new Vector2(0.5f, 0.5f), Vector2.zero, Vector2.zero);
            return go;
        }

        public static Text CreateText(
            Transform parent,
            string name,
            string content,
            int fontSize,
            FontStyle style,
            Color color,
            TextAnchor align,
            Vector2 anchor,
            Vector2 pivot,
            Vector2 pos,
            Vector2 size)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var t = go.AddComponent<Text>();
            t.font = DefaultFont();
            t.text = content;
            t.fontSize = fontSize;
            t.fontStyle = style;
            t.color = color;
            t.alignment = align;
            t.horizontalOverflow = HorizontalWrapMode.Wrap;
            t.verticalOverflow = VerticalWrapMode.Overflow;
            var r = go.GetComponent<RectTransform>();
            r.anchorMin = anchor;
            r.anchorMax = anchor;
            r.pivot = pivot;
            r.anchoredPosition = pos;
            r.sizeDelta = size;
            return t;
        }

        public static Button CreateButton(
            Transform parent,
            string name,
            string label,
            Color bgColor,
            Color textColor,
            int fontSize,
            Vector2 anchor,
            Vector2 pivot,
            Vector2 pos,
            Vector2 size,
            Action onClick)
        {
            var go = CreatePanel(parent, name, bgColor, anchor, anchor, pivot, pos, size);
            var btn = go.AddComponent<Button>();
            var colors = btn.colors;
            colors.normalColor = Color.white;
            colors.highlightedColor = new Color(1.08f, 1.08f, 1.08f, 1f);
            colors.pressedColor = new Color(0.80f, 0.80f, 0.80f, 1f);
            btn.colors = colors;
            btn.onClick.AddListener(() =>
            {
                AnimeLegends.Audio.CombatSfxPlayer.EnsureInstance().PlayUiClick();
                onClick?.Invoke();
            });

            var t = CreateText(go.transform, "Label", label, fontSize, FontStyle.Bold, textColor,
                TextAnchor.MiddleCenter, new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, size - new Vector2(16f, 8f));
            t.raycastTarget = false;
            return btn;
        }

        public static InputField CreateInputField(
            Transform parent,
            string name,
            string initialValue,
            string placeholder,
            int maxChars,
            Vector2 anchor,
            Vector2 pivot,
            Vector2 pos,
            Vector2 size)
        {
            var go = CreatePanel(parent, name, new Color(0.02f, 0.05f, 0.11f, 0.96f), anchor, anchor, pivot, pos, size);
            var text = CreateText(go.transform, "Text", initialValue, 26, FontStyle.Normal, Color.white,
                TextAnchor.MiddleLeft, Vector2.zero, new Vector2(0f, 0.5f), new Vector2(18f, 0f), size - new Vector2(36f, 8f));
            var tr = text.GetComponent<RectTransform>();
            tr.anchorMin = Vector2.zero;
            tr.anchorMax = Vector2.one;
            tr.offsetMin = new Vector2(18f, 4f);
            tr.offsetMax = new Vector2(-18f, -4f);

            var ph = CreateText(go.transform, "Placeholder", placeholder, 24, FontStyle.Italic, new Color(1f, 1f, 1f, 0.42f),
                TextAnchor.MiddleLeft, Vector2.zero, new Vector2(0f, 0.5f), new Vector2(18f, 0f), size - new Vector2(36f, 8f));
            var phr = ph.GetComponent<RectTransform>();
            phr.anchorMin = Vector2.zero;
            phr.anchorMax = Vector2.one;
            phr.offsetMin = new Vector2(18f, 4f);
            phr.offsetMax = new Vector2(-18f, -4f);

            var input = go.AddComponent<InputField>();
            input.textComponent = text;
            input.placeholder = ph;
            input.characterLimit = maxChars;
            input.text = initialValue ?? string.Empty;
            return input;
        }

        public static Slider CreateSlider(
            Transform parent,
            string name,
            float min,
            float max,
            float value,
            Color fillColor,
            Vector2 anchor,
            Vector2 pivot,
            Vector2 pos,
            Vector2 size,
            Action<float> onChanged)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var rect = go.AddComponent<RectTransform>();
            rect.anchorMin = anchor;
            rect.anchorMax = anchor;
            rect.pivot = pivot;
            rect.anchoredPosition = pos;
            rect.sizeDelta = size;

            var bg = CreatePanel(go.transform, "Background", new Color(1f, 1f, 1f, 0.16f),
                new Vector2(0f, 0.3f), new Vector2(1f, 0.7f), new Vector2(0.5f, 0.5f), Vector2.zero, Vector2.zero);

            var fillArea = new GameObject("FillArea");
            fillArea.transform.SetParent(go.transform, false);
            var faRect = fillArea.AddComponent<RectTransform>();
            faRect.anchorMin = new Vector2(0f, 0.3f);
            faRect.anchorMax = new Vector2(1f, 0.7f);
            faRect.offsetMin = Vector2.zero;
            faRect.offsetMax = Vector2.zero;

            var fill = CreatePanel(fillArea.transform, "Fill", fillColor,
                Vector2.zero, Vector2.one, new Vector2(0.5f, 0.5f), Vector2.zero, Vector2.zero);

            var handleArea = new GameObject("HandleArea");
            handleArea.transform.SetParent(go.transform, false);
            var haRect = handleArea.AddComponent<RectTransform>();
            haRect.anchorMin = Vector2.zero;
            haRect.anchorMax = Vector2.one;
            haRect.offsetMin = new Vector2(16f, 0f);
            haRect.offsetMax = new Vector2(-16f, 0f);

            var handle = CreatePanel(handleArea.transform, "Handle", Gold,
                new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), new Vector2(0.5f, 0.5f), Vector2.zero, new Vector2(36f, 44f));

            var slider = go.AddComponent<Slider>();
            slider.fillRect = fill.GetComponent<RectTransform>();
            slider.handleRect = handle.GetComponent<RectTransform>();
            slider.targetGraphic = handle.GetComponent<Image>();
            slider.minValue = min;
            slider.maxValue = max;
            slider.value = value;
            slider.onValueChanged.AddListener(v => onChanged?.Invoke(v));
            return slider;
        }
    }
}
