using System;
using System.Threading.Tasks;
using AnimeLegends.Core;
using GLTFast;
using UnityEngine;
using UnityEngine.Rendering;

namespace AnimeLegends.Arena
{
    /// <summary>
    /// Loads the real sculpted Sakura Sky Citadel GLB arena at runtime using glTFast
    /// and configures mobile-tuned URP lighting, soft shadows, and atmospheric fog.
    /// </summary>
    public sealed class ArenaLoader : MonoBehaviour
    {
        public const string ArenaGlbRelativePath = "environments/ancient_sky_temple.glb";

        public bool IsLoaded { get; private set; }
        public float Progress { get; private set; }
        public string StatusMessage { get; private set; } = "Preparing Sakura Sky Citadel...";
        public GameObject ArenaRoot { get; private set; }

        public event Action<bool, string> OnArenaLoaded;

        private GltfImport _gltf;

        public async Task LoadArenaAsync()
        {
            if (IsLoaded) return;

            ConfigureAtmosphereAndLighting();

            try
            {
                Progress = 0.15f;
                StatusMessage = "Loading arena geometry...";
                byte[] glbBytes = await StreamingAssetLoader.LoadBytesAsync(ArenaGlbRelativePath);

                Progress = 0.48f;
                StatusMessage = "Parsing PBR textures & materials...";
                _gltf = new GltfImport();
                bool loaded = await _gltf.LoadGltfBinary(glbBytes, new Uri(StreamingAssetLoader.BuildUri(ArenaGlbRelativePath)));
                if (!loaded)
                {
                    throw new InvalidOperationException("glTFast failed to parse ancient_sky_temple.glb.");
                }

                Progress = 0.78f;
                StatusMessage = "Instantiating Sakura Sky Citadel...";
                ArenaRoot = new GameObject("SakuraSkyCitadel");
                ArenaRoot.transform.SetParent(transform, false);
                bool instantiated = await _gltf.InstantiateMainSceneAsync(ArenaRoot.transform);
                if (!instantiated)
                {
                    throw new InvalidOperationException("glTFast failed to instantiate Sakura Sky Citadel scene.");
                }

                OptimizeLoadedMeshes(ArenaRoot);
                Progress = 1.0f;
                StatusMessage = "Sakura Sky Citadel ready";
                IsLoaded = true;
                OnArenaLoaded?.Invoke(true, StatusMessage);
            }
            catch (Exception ex)
            {
                StatusMessage = $"Arena load failed: {ex.Message}";
                Debug.LogError($"[ArenaLoader] {ex}");
                OnArenaLoaded?.Invoke(false, StatusMessage);
            }
        }

        private void ConfigureAtmosphereAndLighting()
        {
            // Golden-hour sakura sky lighting tuned for mobile URP
            RenderSettings.ambientMode = AmbientMode.Trilight;
            RenderSettings.ambientSkyColor = new Color(0.58f, 0.72f, 0.96f, 1f);
            RenderSettings.ambientEquatorColor = new Color(0.95f, 0.72f, 0.68f, 1f);
            RenderSettings.ambientGroundColor = new Color(0.24f, 0.20f, 0.30f, 1f);
            RenderSettings.fog = true;
            RenderSettings.fogMode = FogMode.ExponentialSquared;
            RenderSettings.fogColor = new Color(0.84f, 0.74f, 0.80f, 1f);
            RenderSettings.fogDensity = 0.011f;

            // Key Sun Light
            var sunGo = new GameObject("SunKeyLight");
            sunGo.transform.SetParent(transform, false);
            sunGo.transform.rotation = Quaternion.Euler(42f, -38f, 0f);
            var sun = sunGo.AddComponent<Light>();
            sun.type = LightType.Directional;
            sun.color = new Color(1.0f, 0.92f, 0.82f, 1f);
            sun.intensity = 1.55f;
            sun.shadows = LightShadows.Soft;
            sun.shadowStrength = 0.72f;
            sun.shadowBias = 0.05f;
            sun.shadowNormalBias = 0.4f;

            // Cool Rim Fill Light (no shadow map cost on mobile)
            var rimGo = new GameObject("SkyRimLight");
            rimGo.transform.SetParent(transform, false);
            rimGo.transform.rotation = Quaternion.Euler(28f, 145f, 0f);
            var rim = rimGo.AddComponent<Light>();
            rim.type = LightType.Directional;
            rim.color = new Color(0.56f, 0.76f, 1.0f, 1f);
            rim.intensity = 0.48f;
            rim.shadows = LightShadows.None;
        }

        private static void OptimizeLoadedMeshes(GameObject root)
        {
            foreach (Renderer renderer in root.GetComponentsInChildren<Renderer>(true))
            {
                bool isSkyDome = renderer.gameObject.name.IndexOf("SkyDome", StringComparison.OrdinalIgnoreCase) >= 0;
                renderer.shadowCastingMode = isSkyDome ? ShadowCastingMode.Off : ShadowCastingMode.On;
                renderer.receiveShadows = !isSkyDome;
            }
        }

        private void OnDestroy()
        {
            _gltf?.Dispose();
            _gltf = null;
        }
    }
}
