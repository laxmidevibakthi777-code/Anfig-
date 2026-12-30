using System;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace AnimeLegends.InputUI
{
    /// <summary>
    /// Modular UI element builders and pointer relays for MobileTouchInput.
    /// Keeps combat HUD code concise, reusable, and under 500 lines per file.
    /// </summary>
    internal static class CombatHudWidgets
    {
        public static GameObject CreatePanel(Transform parent, string name, Color color, Vector2 anchor, Vector2 pivot, Vector2 pos, Vector2 size)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var img = go.AddComponent<Image>();
            img.color = color;
            var rect = go.GetComponent<RectTransform>();
            rect.anchorMin = anchor;
            rect.anchorMax = anchor;
            rect.pivot = pivot;
            rect.anchoredPosition = pos;
            rect.sizeDelta = size;
            return go;
        }

        public static Text CreateLabel(Transform parent, string name, string content, Font font, int size, FontStyle style, Color color, Vector2 pos, Vector2 box, TextAnchor align)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var t = go.AddComponent<Text>();
            t.font = font;
            t.text = content;
            t.fontSize = size;
            t.fontStyle = style;
            t.color = color;
            t.alignment = align;
            var r = go.GetComponent<RectTransform>();
            r.anchorMin = new Vector2(0f, 1f);
            r.anchorMax = new Vector2(0f, 1f);
            r.pivot = new Vector2(0f, 1f);
            r.anchoredPosition = pos;
            r.sizeDelta = box;
            return t;
        }

        public static Text CreateCenteredLabel(Transform parent, string name, string content, Font font, int size, FontStyle style, Color color, Vector2 box)
        {
            var go = new GameObject(name);
            go.transform.SetParent(parent, false);
            var t = go.AddComponent<Text>();
            t.font = font;
            t.text = content;
            t.fontSize = size;
            t.fontStyle = style;
            t.color = color;
            t.alignment = TextAnchor.MiddleCenter;
            t.raycastTarget = false;
            var r = go.GetComponent<RectTransform>();
            r.anchorMin = new Vector2(0.5f, 0.5f);
            r.anchorMax = new Vector2(0.5f, 0.5f);
            r.pivot = new Vector2(0.5f, 0.5f);
            r.anchoredPosition = Vector2.zero;
            r.sizeDelta = box;
            return t;
        }

        public static Image CreateBar(Transform parent, string name, Color fillColor, Vector2 pos, Vector2 size)
        {
            var bg = CreatePanel(parent, name + "Bg", new Color(1f, 1f, 1f, 0.16f),
                new Vector2(0f, 1f), new Vector2(0f, 1f), pos, size);
            var fillGo = new GameObject(name + "Fill");
            fillGo.transform.SetParent(bg.transform, false);
            var img = fillGo.AddComponent<Image>();
            img.color = fillColor;
            img.type = Image.Type.Filled;
            img.fillMethod = Image.FillMethod.Horizontal;
            img.fillOrigin = (int)Image.OriginHorizontal.Left;
            img.fillAmount = 1f;
            var r = fillGo.GetComponent<RectTransform>();
            r.anchorMin = Vector2.zero;
            r.anchorMax = Vector2.one;
            r.offsetMin = Vector2.zero;
            r.offsetMax = Vector2.zero;
            return img;
        }

        public static void CreateActionButton(Transform parent, string name, string label, Font font,
            Vector2 anchor, Vector2 pos, Vector2 size, Color bgColor, Action onDown, Action onUp)
        {
            var go = CreatePanel(parent, name, bgColor, anchor, anchor, pos, size);
            CreateCenteredLabel(go.transform, "Label", label, font, 22, FontStyle.Bold, Color.white, size);
            var relay = go.AddComponent<PressRelay>();
            relay.OnPressed = onDown;
            relay.OnReleased = onUp;
        }
    }

    internal sealed class JoystickRelay : MonoBehaviour, IPointerDownHandler, IDragHandler, IPointerUpHandler
    {
        public float MaxRadius = 86f;
        public event Action<Vector2> OnAxisChanged;
        private RectTransform _rect;

        private void Awake() => _rect = GetComponent<RectTransform>();

        public void OnPointerDown(PointerEventData eventData) => UpdateFromPointer(eventData);
        public void OnDrag(PointerEventData eventData) => UpdateFromPointer(eventData);
        public void OnPointerUp(PointerEventData eventData) => OnAxisChanged?.Invoke(Vector2.zero);

        private void UpdateFromPointer(PointerEventData eventData)
        {
            if (_rect == null) return;
            RectTransformUtility.ScreenPointToLocalPointInRectangle(_rect, eventData.position, eventData.pressEventCamera, out Vector2 local);
            Vector2 clamped = Vector2.ClampMagnitude(local / Mathf.Max(1f, MaxRadius), 1f);
            OnAxisChanged?.Invoke(clamped);
        }
    }

    internal sealed class PointerDragRelay : MonoBehaviour, IDragHandler
    {
        public event Action<Vector2> OnDragDelta;
        public void OnDrag(PointerEventData eventData) => OnDragDelta?.Invoke(eventData.delta);
    }

    internal sealed class PressRelay : MonoBehaviour, IPointerDownHandler, IPointerUpHandler
    {
        public Action OnPressed;
        public Action OnReleased;
        public void OnPointerDown(PointerEventData eventData) => OnPressed?.Invoke();
        public void OnPointerUp(PointerEventData eventData) => OnReleased?.Invoke();
    }
}
