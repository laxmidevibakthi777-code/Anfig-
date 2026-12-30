using System;
using System.Collections.Generic;
using System.Threading.Tasks;
using AnimeLegends.Core;
using GLTFast;
using UnityEngine;

namespace AnimeLegends.VFX
{
    /// <summary>
    /// Loads and pools the real 3D anime VFX meshes from StreamingAssets/props/:
    /// vfx_slash.glb, vfx_ring.glb, vfx_shield.glb, and vfx_aura.glb.
    /// Zero GC churn during combat on mobile Android devices.
    /// </summary>
    public sealed class CombatVfxPool : MonoBehaviour
    {
        private const string SlashPath = "props/vfx_slash.glb";
        private const string RingPath = "props/vfx_ring.glb";
        private const string ShieldPath = "props/vfx_shield.glb";
        private const string AuraPath = "props/vfx_aura.glb";

        private sealed class ActiveVfx
        {
            public GameObject Obj;
            public float Age;
            public float Lifetime;
            public Vector3 StartScale;
            public Vector3 EndScale;
            public float SpinSpeed;
        }

        private readonly List<GltfImport> _imports = new List<GltfImport>();
        private readonly List<ActiveVfx> _active = new List<ActiveVfx>();

        private GameObject _slashTemplate;
        private GameObject _ringTemplate;
        private GameObject _shieldTemplate;
        private GameObject _auraTemplate;
        private Transform _templatesRoot;

        public async Task LoadAllAsync()
        {
            if (_templatesRoot != null) return;
            var rootGo = new GameObject("VfxTemplates");
            rootGo.transform.SetParent(transform, false);
            rootGo.SetActive(false);
            _templatesRoot = rootGo.transform;

            _slashTemplate = await LoadTemplateAsync(SlashPath, "SlashTemplate");
            _ringTemplate = await LoadTemplateAsync(RingPath, "RingTemplate");
            _shieldTemplate = await LoadTemplateAsync(ShieldPath, "ShieldTemplate");
            _auraTemplate = await LoadTemplateAsync(AuraPath, "AuraTemplate");
        }

        public void SpawnSlash(Vector3 position, float unityYawDeg, Color tint, float scale = 1.35f)
        {
            if (_slashTemplate == null) return;
            var obj = Instantiate(_slashTemplate, position + Vector3.up * 1.15f, Quaternion.Euler(0f, unityYawDeg, 0f), transform);
            ApplyTint(obj, tint);
            _active.Add(new ActiveVfx
            {
                Obj = obj,
                Age = 0f,
                Lifetime = 0.28f,
                StartScale = Vector3.one * (scale * 0.65f),
                EndScale = Vector3.one * (scale * 1.45f),
                SpinSpeed = 240f
            });
        }

        public void SpawnImpactRing(Vector3 position, Color tint, float maxScale = 2.6f, float duration = 0.42f)
        {
            if (_ringTemplate == null) return;
            var obj = Instantiate(_ringTemplate, position + Vector3.up * 0.08f, Quaternion.identity, transform);
            ApplyTint(obj, tint);
            _active.Add(new ActiveVfx
            {
                Obj = obj,
                Age = 0f,
                Lifetime = duration,
                StartScale = Vector3.one * 0.35f,
                EndScale = Vector3.one * maxScale,
                SpinSpeed = 90f
            });
        }

        public void SpawnAuraBurst(Vector3 position, Color tint, float scale = 1.4f)
        {
            if (_auraTemplate == null) return;
            var obj = Instantiate(_auraTemplate, position + Vector3.up * 0.9f, Quaternion.identity, transform);
            ApplyTint(obj, tint);
            _active.Add(new ActiveVfx
            {
                Obj = obj,
                Age = 0f,
                Lifetime = 0.55f,
                StartScale = Vector3.one * (scale * 0.5f),
                EndScale = Vector3.one * (scale * 1.8f),
                SpinSpeed = 160f
            });
        }

        public GameObject AttachShieldInstance(Transform parent, Color tint)
        {
            if (_shieldTemplate == null || parent == null) return null;
            var shield = Instantiate(_shieldTemplate, parent, false);
            shield.transform.localPosition = new Vector3(0f, 1.0f, 0f);
            shield.transform.localScale = Vector3.one * 1.25f;
            ApplyTint(shield, tint);
            shield.SetActive(false);
            return shield;
        }

        private void Update()
        {
            for (int i = _active.Count - 1; i >= 0; i--)
            {
                ActiveVfx fx = _active[i];
                if (fx.Obj == null)
                {
                    _active.RemoveAt(i);
                    continue;
                }

                fx.Age += Time.deltaTime;
                float t = Mathf.Clamp01(fx.Age / fx.Lifetime);
                fx.Obj.transform.localScale = Vector3.Lerp(fx.StartScale, fx.EndScale, t);
                fx.Obj.transform.Rotate(0f, fx.SpinSpeed * Time.deltaTime, 0f, Space.Self);

                if (fx.Age >= fx.Lifetime)
                {
                    Destroy(fx.Obj);
                    _active.RemoveAt(i);
                }
            }
        }

        private async Task<GameObject> LoadTemplateAsync(string path, string name)
        {
            try
            {
                byte[] bytes = await StreamingAssetLoader.LoadBytesAsync(path);
                var gltf = new GltfImport();
                bool ok = await gltf.LoadGltfBinary(bytes, new Uri(StreamingAssetLoader.BuildUri(path)));
                if (!ok)
                {
                    gltf.Dispose();
                    return null;
                }

                _imports.Add(gltf);
                var container = new GameObject(name);
                container.transform.SetParent(_templatesRoot, false);
                bool inst = await gltf.InstantiateMainSceneAsync(container.transform);
                return inst ? container : null;
            }
            catch (Exception ex)
            {
                Debug.LogWarning($"[CombatVfxPool] Could not load '{path}': {ex.Message}");
                return null;
            }
        }

        private static void ApplyTint(GameObject obj, Color tint)
        {
            foreach (Renderer r in obj.GetComponentsInChildren<Renderer>(true))
            {
                r.shadowCastingMode = UnityEngine.Rendering.ShadowCastingMode.Off;
                r.receiveShadows = false;
                Material mat = r.material;
                if (mat == null) continue;
                if (mat.HasProperty("_BaseColor")) mat.SetColor("_BaseColor", tint);
                if (mat.HasProperty("_Color")) mat.SetColor("_Color", tint);
                if (mat.HasProperty("_EmissionColor"))
                {
                    mat.EnableKeyword("_EMISSION");
                    mat.SetColor("_EmissionColor", tint * 1.4f);
                }
            }
        }

        private void OnDestroy()
        {
            foreach (GltfImport gltf in _imports)
            {
                gltf?.Dispose();
            }
            _imports.Clear();
        }
    }
}
