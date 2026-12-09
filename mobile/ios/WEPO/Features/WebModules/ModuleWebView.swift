import SwiftUI
import WebKit
import SafariServices

/// 仅用于会议房间的现有 WebRTC 页面；其余业务页面均为原生 SwiftUI。
/// 原生壳负责登录态、导航、文件选择、相机/麦克风和返回行为。
struct ModuleWebView: UIViewRepresentable {
    let module: ModuleCatalog
    var detailId: String?
    var pathOverride: String?

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.preferences.javaScriptCanOpenWindowsAutomatically = true
        let token = KeychainStore.shared.token ?? ""
        let workspaceHost = APIClient.shared.baseURL.host ?? ""
        let bootstrap = """
        (function() {
          try {
            if (window.top === window.self && location.hostname === \(jsString(workspaceHost))) {
              localStorage.setItem('wepo.token', \(jsString(token)));
              document.documentElement.dataset.wepoNative = 'ios';
            }
          } catch (e) {}
        })();
        """
        // 只向主框架的工作空间源写入登录态，避免第三方 iframe 读取令牌。
        config.userContentController.addUserScript(WKUserScript(source: bootstrap, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.uiDelegate = context.coordinator
        webView.allowsBackForwardNavigationGestures = true
        webView.scrollView.contentInsetAdjustmentBehavior = .automatic
        webView.isOpaque = false
        webView.backgroundColor = .clear
        context.coordinator.webView = webView
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        guard !context.coordinator.didLoad else { return }
        let base = APIClient.shared.baseURL.absoluteString.hasSuffix("/")
            ? String(APIClient.shared.baseURL.absoluteString.dropLast())
            : APIClient.shared.baseURL.absoluteString
        var path = pathOverride ?? module.webPath
        if let detailId { path += "/\(detailId)" }
        guard let url = URL(string: base + path) else { return }
        var request = URLRequest(url: url)
        request.setValue("Bearer \(KeychainStore.shared.token ?? "")", forHTTPHeaderField: "Authorization")
        webView.load(request)
        context.coordinator.didLoad = true
    }

    private func jsString(_ value: String) -> String {
        let data = try? JSONSerialization.data(withJSONObject: [value])
        let array = String(data: data ?? Data("[]".utf8), encoding: .utf8) ?? "[\"\"]"
        return String(array.dropFirst().dropLast())
    }

    final class Coordinator: NSObject, WKNavigationDelegate, WKUIDelegate {
        weak var webView: WKWebView?
        var didLoad = false

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            if let url = navigationAction.request.url, url.scheme == "wepo" {
                decisionHandler(.cancel)
                return
            }
            // 外部文档、电话和系统链接交给 iOS，避免困在业务 WebView 中。
            if let url = navigationAction.request.url,
               url.host?.lowercased() != APIClient.shared.baseURL.host?.lowercased(),
               navigationAction.navigationType == .linkActivated,
               UIApplication.shared.canOpenURL(url) {
                UIApplication.shared.open(url)
                decisionHandler(.cancel)
                return
            }
            decisionHandler(.allow)
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            webView.evaluateJavaScript("document.documentElement.dataset.wepoNative = 'ios';")
        }

        func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
            let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
            alert.addAction(UIAlertAction(title: "确定", style: .default) { _ in completionHandler() })
            topController()?.present(alert, animated: true)
        }

        func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void) {
            let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
            alert.addAction(UIAlertAction(title: "取消", style: .cancel) { _ in completionHandler(false) })
            alert.addAction(UIAlertAction(title: "确定", style: .default) { _ in completionHandler(true) })
            topController()?.present(alert, animated: true)
        }

        private func topController() -> UIViewController? {
            guard var top = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first?.keyWindow?.rootViewController else { return nil }
            while let presented = top.presentedViewController { top = presented }
            return top
        }
    }
}

struct ModuleContainerView: View {
    let module: ModuleCatalog
    var detailId: String?
    var body: some View {
        ModuleDestinationView(module: module, detailId: detailId)
    }
}
