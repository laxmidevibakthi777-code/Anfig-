using System;
using System.IO;
using System.Threading.Tasks;
using UnityEngine;
using UnityEngine.Networking;

namespace AnimeLegends.Core
{
    /// <summary>
    /// Cross-platform loader for files inside Application.streamingAssetsPath.
    /// Android packages StreamingAssets inside the APK (jar:file://...), so
    /// UnityWebRequest is required instead of System.IO.File.
    /// </summary>
    public static class StreamingAssetLoader
    {
        public static string BuildUri(string relativePath)
        {
            string normalized = relativePath.Replace('\\', '/').TrimStart('/');
            string basePath = Application.streamingAssetsPath.TrimEnd('/');
            string combined = $"{basePath}/{normalized}";

            if (combined.Contains("://", StringComparison.Ordinal))
            {
                return combined;
            }
            return $"file://{combined}";
        }

        public static async Task<byte[]> LoadBytesAsync(string relativePath)
        {
            string uri = BuildUri(relativePath);
            using var request = UnityWebRequest.Get(uri);
            var op = request.SendWebRequest();
            while (!op.isDone)
            {
                await Task.Yield();
            }

            if (request.result != UnityWebRequest.Result.Success)
            {
                throw new IOException($"Failed to load StreamingAsset '{relativePath}' ({uri}): {request.error}");
            }

            return request.downloadHandler.data;
        }

        public static async Task<Texture2D> LoadTextureAsync(string relativePath)
        {
            string uri = BuildUri(relativePath);
            using var request = UnityWebRequestTexture.GetTexture(uri, nonReadable: false);
            var op = request.SendWebRequest();
            while (!op.isDone)
            {
                await Task.Yield();
            }

            if (request.result != UnityWebRequest.Result.Success)
            {
                throw new IOException($"Failed to load texture '{relativePath}' ({uri}): {request.error}");
            }

            return DownloadHandlerTexture.GetContent(request);
        }
    }
}
