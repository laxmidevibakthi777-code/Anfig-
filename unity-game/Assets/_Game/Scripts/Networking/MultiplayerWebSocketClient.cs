using System;
using System.Collections.Concurrent;
using System.Net.WebSockets;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using Newtonsoft.Json;
using UnityEngine;

namespace AnimeLegends.Networking
{
    /// <summary>
    /// Thread-safe WebSocket transport built on System.Net.WebSockets.ClientWebSocket
    /// (works natively on Android IL2CPP with zero third-party native plugins).
    /// Incoming JSON frames are queued and dispatched strictly on Unity's main thread.
    /// </summary>
    public sealed class MultiplayerWebSocketClient : IDisposable
    {
        private ClientWebSocket _ws;
        private CancellationTokenSource _cts;
        private readonly SemaphoreSlim _sendLock = new SemaphoreSlim(1, 1);
        private readonly ConcurrentQueue<string> _incoming = new ConcurrentQueue<string>();
        private readonly ConcurrentQueue<string> _errors = new ConcurrentQueue<string>();
        private volatile bool _disconnectPending;
        private string _disconnectReason;

        public bool IsConnected => _ws != null && _ws.State == WebSocketState.Open;

        public event Action OnConnected;
        public event Action<string> OnDisconnected;
        public event Action<string> OnError;
        public event Action<string> OnRawJsonMessage;

        public async Task ConnectAsync(string wsUrl)
        {
            if (string.IsNullOrWhiteSpace(wsUrl) || wsUrl.Equals("UNCONFIGURED", StringComparison.OrdinalIgnoreCase))
            {
                throw new InvalidOperationException(
                    "Server URL is not configured yet. Deploy /server and set wsUrl in Assets/StreamingAssets/config.json.");
            }

            if (!Uri.TryCreate(wsUrl.Trim(), UriKind.Absolute, out Uri uri) ||
                (uri.Scheme != "wss" && uri.Scheme != "ws"))
            {
                throw new ArgumentException("Server URL must start with wss:// (or ws:// for local testing).");
            }

            await DisconnectAsync();

            _ws = new ClientWebSocket();
            _ws.Options.KeepAliveInterval = TimeSpan.FromSeconds(15);
            _cts = new CancellationTokenSource();

            await _ws.ConnectAsync(uri, _cts.Token);
            OnConnected?.Invoke();

            _ = Task.Run(() => ReceiveLoopAsync(_ws, _cts.Token));
        }

        public async Task SendJsonAsync(object payload)
        {
            if (!IsConnected || _cts == null) return;
            string json = JsonConvert.SerializeObject(payload);
            byte[] bytes = Encoding.UTF8.GetBytes(json);
            var segment = new ArraySegment<byte>(bytes);

            await _sendLock.WaitAsync(_cts.Token);
            try
            {
                if (_ws != null && _ws.State == WebSocketState.Open)
                {
                    await _ws.SendAsync(segment, WebSocketMessageType.Text, true, _cts.Token);
                }
            }
            finally
            {
                _sendLock.Release();
            }
        }

        public void DrainMainThreadQueues()
        {
            while (_errors.TryDequeue(out string err))
            {
                OnError?.Invoke(err);
            }

            while (_incoming.TryDequeue(out string json))
            {
                OnRawJsonMessage?.Invoke(json);
            }

            if (_disconnectPending)
            {
                _disconnectPending = false;
                string reason = _disconnectReason ?? "Connection closed";
                _disconnectReason = null;
                OnDisconnected?.Invoke(reason);
            }
        }

        public async Task DisconnectAsync()
        {
            if (_cts != null)
            {
                try { _cts.Cancel(); } catch { /* ignore */ }
            }

            if (_ws != null)
            {
                try
                {
                    if (_ws.State == WebSocketState.Open || _ws.State == WebSocketState.CloseReceived)
                    {
                        await _ws.CloseAsync(WebSocketCloseStatus.NormalClosure, "Client disconnect", CancellationToken.None);
                    }
                }
                catch { /* ignore close errors */ }
                _ws.Dispose();
                _ws = null;
            }

            _cts?.Dispose();
            _cts = null;
        }

        private async Task ReceiveLoopAsync(ClientWebSocket ws, CancellationToken ct)
        {
            var buffer = new byte[8192];
            var sb = new StringBuilder(4096);

            try
            {
                while (!ct.IsCancellationRequested && ws.State == WebSocketState.Open)
                {
                    sb.Clear();
                    WebSocketReceiveResult result;
                    do
                    {
                        result = await ws.ReceiveAsync(new ArraySegment<byte>(buffer), ct);
                        if (result.MessageType == WebSocketMessageType.Close)
                        {
                            _disconnectReason = string.IsNullOrEmpty(result.CloseStatusDescription)
                                ? $"Closed ({(int?)result.CloseStatus ?? 1000})"
                                : result.CloseStatusDescription;
                            _disconnectPending = true;
                            return;
                        }

                        if (result.Count > 0)
                        {
                            sb.Append(Encoding.UTF8.GetString(buffer, 0, result.Count));
                        }
                    } while (!result.EndOfMessage && !ct.IsCancellationRequested);

                    if (sb.Length > 0)
                    {
                        _incoming.Enqueue(sb.ToString());
                    }
                }
            }
            catch (OperationCanceledException)
            {
                // Expected on clean shutdown
            }
            catch (Exception ex)
            {
                _errors.Enqueue(ex.Message);
                _disconnectReason = ex.Message;
                _disconnectPending = true;
            }
        }

        public void Dispose()
        {
            _ = DisconnectAsync();
        }
    }
}
