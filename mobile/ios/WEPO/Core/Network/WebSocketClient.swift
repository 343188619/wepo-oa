import Foundation

final class WebSocketClient: NSObject, URLSessionWebSocketDelegate {
    private let tokenProvider: () -> String?
    private let onEvent: ([String: Any]) -> Void
    private var task: URLSessionWebSocketTask?
    private var session: URLSession?
    private var retryCount = 0
    private var closed = false
    private var generation = 0
    private var didOpenSocket = false
    var onConnected: (() -> Void)?

    init(tokenProvider: @escaping () -> String?, onEvent: @escaping ([String: Any]) -> Void) {
        self.tokenProvider = tokenProvider
        self.onEvent = onEvent
    }

    func connect() {
        guard !closed, let token = tokenProvider(),
              var components = URLComponents(url: APIClient.shared.baseURL, resolvingAgainstBaseURL: false) else { return }
        components.scheme = components.scheme?.lowercased() == "http" ? "ws" : "wss"
        let prefix = components.path.hasSuffix("/") ? String(components.path.dropLast()) : components.path
        components.path = prefix + "/ws"
        components.queryItems = [URLQueryItem(name: "token", value: token)]
        guard let url = components.url else { return }
        closed = false
        generation += 1
        task?.cancel(with: .goingAway, reason: nil)
        session?.invalidateAndCancel()
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 30
        session = URLSession(configuration: config, delegate: self, delegateQueue: .main)
        task = session?.webSocketTask(with: url)
        didOpenSocket = false
        task?.resume()
        let currentGeneration = generation
        receive(generation: currentGeneration)
        sendPing(generation: currentGeneration)
    }

    private func receive(generation: Int) {
        guard !closed, generation == self.generation, let socket = task else { return }
        socket.receive { [weak self] result in
            guard let self, !self.closed, generation == self.generation, self.task === socket else { return }
            switch result {
            case .success(let message):
                if case .string(let text) = message,
                   let data = text.data(using: .utf8),
                   let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
                    self.retryCount = 0
                    self.onEvent(object)
                }
                self.receive(generation: generation)
            case .failure:
                self.scheduleReconnect(generation: generation)
            }
        }
    }

    private func sendPing(generation: Int) {
        guard !closed, generation == self.generation else { return }
        task?.sendPing { [weak self] error in
            guard let self, !self.closed, generation == self.generation, error == nil else { return }
            DispatchQueue.main.asyncAfter(deadline: .now() + 25) {
                self.sendPing(generation: generation)
            }
        }
    }

    private func scheduleReconnect(generation: Int) {
        guard !closed, generation == self.generation else { return }
        retryCount = min(retryCount + 1, 6)
        let delay = min(30, pow(2.0, Double(retryCount)))
        DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in
            guard let self, !self.closed, generation == self.generation else { return }
            self.task?.cancel()
            self.connect()
        }
    }

    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask, didOpenWithProtocol protocol: String?) {
        guard !closed, task === webSocketTask else { return }
        didOpenSocket = true
        retryCount = 0
        onConnected?()
    }

    func disconnect() {
        closed = true
        didOpenSocket = false
        generation += 1
        task?.cancel(with: .goingAway, reason: nil)
        task = nil
        session?.invalidateAndCancel()
        session = nil
    }
}
