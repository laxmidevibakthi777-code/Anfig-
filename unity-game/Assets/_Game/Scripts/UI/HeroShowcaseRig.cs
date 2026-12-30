using System;
using System.Threading.Tasks;
using AnimeLegends.Characters;
using AnimeLegends.Core;
using GLTFast;
using UnityEngine;
using UnityEngine.Rendering;

namespace AnimeLegends.UI
{
    /// <summary>
    /// Genuine 3D studio character showcase displayed behind the Main Menu and
    /// Character Selection screen using studio_pedestal.glb and the selected fighter GLB.
    /// </summary>
    public sealed class HeroShowcaseRig : MonoBehaviour
    {
        private const string PedestalPath = "props/studio_pedestal.glb";

        private Transform _turntable;
        private GltfImport _pedestalGltf;
        private GltfImport _fighterGltf;
        private GameObject _fighterObj;
        private GltfAnimationPlayer _animPlayer;
        private bool _isLoading;
        private float _yawDeg = 165f;
        private bool _autoRotate = true;

        public string LoadedFighterId { get; private set; }

        public void InitializeStudioCamera()
        {
            var camGo = Camera.main != null ? Camera.main.gameObject : new GameObject("Main Camera");
            var cam = camGo.GetComponent<Camera>();
            if (cam == null) cam = camGo.AddComponent<Camera>();
            cam.clearFlags = CameraClearFlags.SolidColor;
            cam.backgroundColor = new Color(0.015f, 0.032f, 0.08f, 1f);
            cam.fieldOfView = 36f;
            cam.nearClipPlane = 0.2f;
            cam.farClipPlane = 60f;
            camGo.tag = "MainCamera";
            camGo.transform.position = new Vector3(-0.75f, 1.38f, 4.35f);
            camGo.transform.LookAt(new Vector3(-0.35f, 0.98f, 0f));

            RenderSettings.ambientMode = AmbientMode.Trilight;
            RenderSettings.ambientSkyColor = new Color(0.45f, 0.58f, 0.85f, 1f);
            RenderSettings.ambientEquatorColor = new Color(0.55f, 0.42f, 0.48f, 1f);
            RenderSettings.ambientGroundColor = new Color(0.08f, 0.09f, 0.14f, 1f);
            RenderSettings.fog = false;

            var keyGo = new GameObject("StudioKeyLight");
            keyGo.transform.SetParent(transform, false);
            keyGo.transform.rotation = Quaternion.Euler(28f, -28f, 0f);
            var key = keyGo.AddComponent<Light>();
            key.type = LightType.Directional;
            key.color = new Color(1.0f, 0.94f, 0.86f, 1f);
            key.intensity = 1.65f;
            key.shadows = LightShadows.Soft;

            var rimGo = new GameObject("StudioRimLight");
            rimGo.transform.SetParent(transform, false);
            rimGo.transform.rotation = Quaternion.Euler(18f, 152f, 0f);
            var rim = rimGo.AddComponent<Light>();
            rim.type = LightType.Directional;
            rim.color = new Color(0.32f, 0.72f, 1.0f, 1f);
            rim.intensity = 1.15f;
            rim.shadows = LightShadows.None;

            var turntableGo = new GameObject("HeroTurntable");
            turntableGo.transform.SetParent(transform, false);
            turntableGo.transform.position = new Vector3(0.48f, 0f, 0f);
            _turntable = turntableGo.transform;
        }

        public async Task LoadPedestalAsync()
        {
            if (_turntable == null || _pedestalGltf != null) return;
            try
            {
                byte[] bytes = await StreamingAssetLoader.LoadBytesAsync(PedestalPath);
                _pedestalGltf = new GltfImport();
                if (await _pedestalGltf.LoadGltfBinary(bytes, new Uri(StreamingAssetLoader.BuildUri(PedestalPath))))
                {
                    var pedestalObj = new GameObject("StudioPedestal");
                    pedestalObj.transform.SetParent(_turntable, false);
                    await _pedestalGltf.InstantiateMainSceneAsync(pedestalObj.transform);
                }
            }
            catch (Exception ex)
            {
                Debug.LogWarning($"[HeroShowcaseRig] Pedestal load skipped: {ex.Message}");
            }
        }

        public async Task ShowFighterAsync(string fighterId)
        {
            if (_isLoading || _turntable == null) return;
            _isLoading = true;
            try
            {
                FighterProfile profile = FighterCatalog.FindById(fighterId);
                byte[] bytes = await StreamingAssetLoader.LoadBytesAsync(profile.GlbRelativePath);

                var nextGltf = new GltfImport();
                bool ok = await nextGltf.LoadGltfBinary(bytes, new Uri(StreamingAssetLoader.BuildUri(profile.GlbRelativePath)));
                if (!ok)
                {
                    nextGltf.Dispose();
                    throw new InvalidOperationException($"Failed to parse {profile.GlbRelativePath}");
                }

                if (_fighterObj != null) Destroy(_fighterObj);
                _fighterGltf?.Dispose();
                _fighterGltf = nextGltf;

                _fighterObj = new GameObject($"Showcase_{profile.Id}");
                _fighterObj.transform.SetParent(_turntable, false);
                await _fighterGltf.InstantiateMainSceneAsync(_fighterObj.transform);

                _animPlayer = new GltfAnimationPlayer(_fighterObj);
                _animPlayer.Play("idle", 0.08f, 1.0f, true);
                LoadedFighterId = profile.Id;
            }
            catch (Exception ex)
            {
                Debug.LogError($"[HeroShowcaseRig] Failed to load fighter '{fighterId}': {ex}");
            }
            finally
            {
                _isLoading = false;
            }
        }

        public void SetShowcaseOffsetX(float worldX)
        {
            if (_turntable != null)
            {
                _turntable.position = new Vector3(worldX, 0f, 0f);
            }
        }

        public void OrbitBy(float deltaPixels)
        {
            _autoRotate = false;
            _yawDeg -= deltaPixels * 0.42f;
        }

        private void Update()
        {
            if (_turntable == null) return;
            if (_autoRotate)
            {
                _yawDeg += Time.deltaTime * 11f;
            }
            _turntable.rotation = Quaternion.Euler(0f, _yawDeg, 0f);
        }

        private void OnDestroy()
        {
            _fighterGltf?.Dispose();
            _pedestalGltf?.Dispose();
        }
    }
}
