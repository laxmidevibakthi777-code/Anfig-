using System;
using System.IO;
using System.Linq;
using AnimeLegends.Core;
using AnimeLegends.UI;
using UnityEditor;
using UnityEditor.Build.Reporting;
using UnityEditor.SceneManagement;
using UnityEngine;
using UnityEngine.Rendering;
using UnityEngine.Rendering.Universal;

namespace AnimeLegends.Editor
{
    /// <summary>
    /// Headless Unity 6 editor configuration & Android APK builder used by GitHub Actions.
    /// Generates the URP asset, bootstrap scene, Android player settings, and compiles
    /// an installable ARM64 IL2CPP APK without requiring a local Unity Editor.
    /// </summary>
    public static class BuildSetup
    {
        private const string BootstrapScenePath = "Assets/_Game/Scenes/00_Bootstrap.unity";
        private const string MainMenuScenePath = "Assets/_Game/Scenes/01_MainMenu.unity";
        private const string ArenaScenePath = "Assets/_Game/Scenes/02_Arena.unity";
        private const string UrpSettingsDir = "Assets/_Game/Settings";
        private const string UrpAssetPath = "Assets/_Game/Settings/AnimeLegends_URP.asset";
        private const string UrpRendererPath = "Assets/_Game/Settings/AnimeLegends_URP_Renderer.asset";
        private const string DefaultApkPath = "build/Android/AnimeLegends-Unity.apk";

        [MenuItem("Anime Legends/Configure Android Project")]
        public static void ConfigureProject()
        {
            EnsureDirectory("Assets/_Game/Scenes");
            EnsureDirectory(UrpSettingsDir);

            ConfigurePlayerSettings();
            ConfigureIconsAndSplash();
            ConfigureUrpAsset();
            EnsureScenes();

            AssetDatabase.SaveAssets();
            AssetDatabase.Refresh();
            Debug.Log("[AnimeLegends] Project configuration complete.");
        }

        /// <summary>
        /// Entry point invoked by GameCI / Unity batchmode:
        /// -executeMethod AnimeLegends.Editor.BuildSetup.PerformAndroidBuild
        /// </summary>
        public static void PerformAndroidBuild()
        {
            try
            {
                ConfigureProject();

                string outputPath = ResolveOutputPath();
                string outputDir = Path.GetDirectoryName(outputPath);
                if (!string.IsNullOrEmpty(outputDir) && !Directory.Exists(outputDir))
                {
                    Directory.CreateDirectory(outputDir);
                }

                ApplyOptionalSigningFromEnv();

                // Force APK (not AAB) for direct download and install on Android phone
                EditorUserBuildSettings.buildAppBundle = false;
                EditorUserBuildSettings.androidBuildSubtarget = MobileTextureSubtarget.ASTC;

                string[] scenes = EditorBuildSettings.scenes
                    .Where(s => s.enabled && !string.IsNullOrEmpty(s.path))
                    .Select(s => s.path)
                    .ToArray();

                if (scenes.Length == 0)
                {
                    throw new InvalidOperationException("No enabled scenes found in EditorBuildSettings.");
                }

                var options = new BuildPlayerOptions
                {
                    scenes = scenes,
                    locationPathName = outputPath,
                    target = BuildTarget.Android,
                    targetGroup = BuildTargetGroup.Android,
                    options = BuildOptions.None
                };

                Debug.Log($"[AnimeLegends] Starting Android APK build -> {outputPath}");
                BuildReport report = BuildPipeline.BuildPlayer(options);
                BuildSummary summary = report.summary;

                Debug.Log($"[AnimeLegends] Build result: {summary.result} | Size: {summary.totalSize} bytes | Errors: {summary.totalErrors} | Warnings: {summary.totalWarnings}");

                if (summary.result != BuildResult.Succeeded)
                {
                    foreach (BuildStep step in report.steps)
                    {
                        foreach (BuildStepMessage msg in step.messages)
                        {
                            if (msg.type == LogType.Error || msg.type == LogType.Exception)
                            {
                                Debug.LogError($"[{step.name}] {msg.content}");
                            }
                        }
                    }
                    EditorApplication.Exit(1);
                    return;
                }

                if (!File.Exists(outputPath))
                {
                    throw new FileNotFoundException($"Expected APK not found after build: {outputPath}");
                }

                Debug.Log($"[AnimeLegends] APK generated successfully: {outputPath}");
                if (Application.isBatchMode)
                {
                    EditorApplication.Exit(0);
                }
            }
            catch (Exception ex)
            {
                Debug.LogError($"[AnimeLegends] Fatal build error: {ex}");
                if (Application.isBatchMode)
                {
                    EditorApplication.Exit(1);
                }
                else
                {
                    throw;
                }
            }
        }

        private static void ConfigurePlayerSettings()
        {
            PlayerSettings.companyName = "AnimeLegends";
            PlayerSettings.productName = "Anime Legends";
            PlayerSettings.bundleVersion = "1.0.0";

            // Use a distinct package name so the Unity APK installs side-by-side with the Kotlin APK
            PlayerSettings.SetApplicationIdentifier(NamedBuildTargetFromAndroid(), "com.aistudio.animelegends.unity");
            PlayerSettings.Android.bundleVersionCode = 1;
            PlayerSettings.Android.minSdkVersion = AndroidSdkVersions.AndroidApiLevel24;
            PlayerSettings.Android.targetSdkVersion = AndroidSdkVersions.AndroidApiLevelAuto;
            PlayerSettings.Android.forceInternetPermission = true;
            PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64;
            PlayerSettings.SetScriptingBackend(NamedBuildTargetFromAndroid(), ScriptingImplementation.IL2CPP);

            // Lock to landscape orientation
            PlayerSettings.defaultInterfaceOrientation = UIOrientation.AutoRotation;
            PlayerSettings.allowedAutorotateToPortrait = false;
            PlayerSettings.allowedAutorotateToPortraitUpsideDown = false;
            PlayerSettings.allowedAutorotateToLandscapeLeft = true;
            PlayerSettings.allowedAutorotateToLandscapeRight = true;

            // Color space & graphics APIs for mobile URP
            PlayerSettings.colorSpace = ColorSpace.Linear;
            PlayerSettings.SetUseDefaultGraphicsAPIs(BuildTarget.Android, true);
            PlayerSettings.stripEngineCode = true;

            // Enable both Unity Input System (for InputSystemUIInputModule/Keyboard) and legacy fallback
            UnityEngine.Object[] psAssets = AssetDatabase.LoadAllAssetsAtPath("ProjectSettings/ProjectSettings.asset");
            if (psAssets != null && psAssets.Length > 0)
            {
                var psSo = new SerializedObject(psAssets[0]);
                SerializedProperty inputProp = psSo.FindProperty("activeInputHandler");
                if (inputProp != null && inputProp.intValue != 2)
                {
                    inputProp.intValue = 2;
                    psSo.ApplyModifiedPropertiesWithoutUndo();
                }
            }
        }

        private static UnityEditor.Build.NamedBuildTarget NamedBuildTargetFromAndroid()
        {
            return UnityEditor.Build.NamedBuildTarget.Android;
        }

        private static void ConfigureIconsAndSplash()
        {
            const string appIconPath = "Assets/_Game/Icons/app_icon.png";
            const string splashLogoPath = "Assets/_Game/Icons/splash_logo.png";

            AssetDatabase.ImportAsset(appIconPath, ImportAssetOptions.ForceSynchronousImport);
            AssetDatabase.ImportAsset(splashLogoPath, ImportAssetOptions.ForceSynchronousImport);

            if (AssetImporter.GetAtPath(appIconPath) is TextureImporter iconImporter)
            {
                iconImporter.textureType = TextureImporterType.Default;
                iconImporter.mipmapEnabled = false;
                iconImporter.alphaIsTransparency = true;
                iconImporter.SaveAndReimport();
            }

            if (AssetImporter.GetAtPath(splashLogoPath) is TextureImporter splashImporter)
            {
                splashImporter.textureType = TextureImporterType.Sprite;
                splashImporter.spriteImportMode = SpriteImportMode.Single;
                splashImporter.mipmapEnabled = false;
                splashImporter.alphaIsTransparency = true;
                splashImporter.SaveAndReimport();
            }

            Texture2D iconTex = AssetDatabase.LoadAssetAtPath<Texture2D>(appIconPath);
            if (iconTex != null)
            {
                int[] sizes = PlayerSettings.GetIconSizes(NamedBuildTargetFromAndroid(), IconKind.Any);
                if (sizes != null && sizes.Length > 0)
                {
                    var icons = new Texture2D[sizes.Length];
                    for (int i = 0; i < icons.Length; i++) icons[i] = iconTex;
                    PlayerSettings.SetIcons(NamedBuildTargetFromAndroid(), icons, IconKind.Any);
                    Debug.Log($"[AnimeLegends] Assigned Android app icon across {icons.Length} slots.");
                }
            }

            Sprite splashSprite = AssetDatabase.LoadAssetAtPath<Sprite>(splashLogoPath);
            if (splashSprite != null)
            {
                PlayerSettings.SplashScreen.show = true;
                PlayerSettings.SplashScreen.backgroundColor = new Color(0.01f, 0.03f, 0.075f, 1f);
                PlayerSettings.SplashScreen.logos = new[]
                {
                    PlayerSettings.SplashScreenLogo.Create(2.0f, splashSprite)
                };
                Debug.Log("[AnimeLegends] Assigned Unity Splash Screen logo.");
            }
        }

        private static void ConfigureUrpAsset()
        {
            UniversalRendererData rendererData = AssetDatabase.LoadAssetAtPath<UniversalRendererData>(UrpRendererPath);
            if (rendererData == null)
            {
                rendererData = ScriptableObject.CreateInstance<UniversalRendererData>();
                AssetDatabase.CreateAsset(rendererData, UrpRendererPath);
            }

            UniversalRenderPipelineAsset urpAsset = AssetDatabase.LoadAssetAtPath<UniversalRenderPipelineAsset>(UrpAssetPath);
            if (urpAsset == null)
            {
                urpAsset = UniversalRenderPipelineAsset.Create(rendererData);
                urpAsset.name = "AnimeLegends_URP";
                urpAsset.renderScale = 1.0f;
                urpAsset.shadowDistance = 35f;
                urpAsset.supportsHDR = false;
                urpAsset.msaaSampleCount = 2;
                AssetDatabase.CreateAsset(urpAsset, UrpAssetPath);
            }

            GraphicsSettings.defaultRenderPipeline = urpAsset;
            QualitySettings.renderPipeline = urpAsset;
            EditorUtility.SetDirty(rendererData);
            EditorUtility.SetDirty(urpAsset);
        }

        private static void EnsureScenes()
        {
            if (!File.Exists(BootstrapScenePath))
            {
                var bootScene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
                var bootstrapGo = new GameObject("BootstrapController");
                bootstrapGo.AddComponent<BootstrapController>();
                EditorSceneManager.SaveScene(bootScene, BootstrapScenePath);
                Debug.Log($"[AnimeLegends] Created scene {BootstrapScenePath}");
            }

            if (!File.Exists(MainMenuScenePath))
            {
                var menuScene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
                var menuGo = new GameObject("MainMenuController");
                menuGo.AddComponent<MainMenuController>();
                EditorSceneManager.SaveScene(menuScene, MainMenuScenePath);
                Debug.Log($"[AnimeLegends] Created scene {MainMenuScenePath}");
            }

            if (!File.Exists(ArenaScenePath))
            {
                var arenaScene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
                var arenaGo = new GameObject("ArenaSceneBootstrap");
                arenaGo.AddComponent<ArenaSceneBootstrap>();
                EditorSceneManager.SaveScene(arenaScene, ArenaScenePath);
                Debug.Log($"[AnimeLegends] Created scene {ArenaScenePath}");
            }

            EditorBuildSettings.scenes = new[]
            {
                new EditorBuildSettingsScene(BootstrapScenePath, true),
                new EditorBuildSettingsScene(MainMenuScenePath, true),
                new EditorBuildSettingsScene(ArenaScenePath, true)
            };
        }

        private static void ApplyOptionalSigningFromEnv()
        {
            string keystorePath = Environment.GetEnvironmentVariable("ANDROID_KEYSTORE_PATH");
            string keystorePass = Environment.GetEnvironmentVariable("ANDROID_KEYSTORE_PASS");
            string keyAlias = Environment.GetEnvironmentVariable("ANDROID_KEY_ALIAS");
            string keyAliasPass = Environment.GetEnvironmentVariable("ANDROID_KEY_ALIAS_PASS");

            if (!string.IsNullOrEmpty(keystorePath) &&
                File.Exists(keystorePath) &&
                !string.IsNullOrEmpty(keystorePass) &&
                !string.IsNullOrEmpty(keyAlias) &&
                !string.IsNullOrEmpty(keyAliasPass))
            {
                PlayerSettings.Android.useCustomKeystore = true;
                PlayerSettings.Android.keystoreName = keystorePath;
                PlayerSettings.Android.keystorePass = keystorePass;
                PlayerSettings.Android.keyaliasName = keyAlias;
                PlayerSettings.Android.keyaliasPass = keyAliasPass;
                Debug.Log("[AnimeLegends] Using custom release keystore from environment.");
            }
            else
            {
                PlayerSettings.Android.useCustomKeystore = false;
                Debug.Log("[AnimeLegends] No custom keystore configured; using Unity debug keystore.");
            }
        }

        private static string ResolveOutputPath()
        {
            string[] args = Environment.GetCommandLineArgs();
            for (int i = 0; i < args.Length - 1; i++)
            {
                if (args[i] == "-buildOutput" || args[i] == "-customBuildPath")
                {
                    string candidate = args[i + 1];
                    if (!string.IsNullOrWhiteSpace(candidate))
                    {
                        return candidate.EndsWith(".apk", StringComparison.OrdinalIgnoreCase)
                            ? candidate
                            : Path.Combine(candidate, "AnimeLegends-Unity.apk");
                    }
                }
            }
            return DefaultApkPath;
        }

        private static void EnsureDirectory(string assetRelativePath)
        {
            if (!AssetDatabase.IsValidFolder(assetRelativePath))
            {
                Directory.CreateDirectory(assetRelativePath);
                AssetDatabase.Refresh();
            }
        }
    }
}
