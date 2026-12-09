import { Component } from 'react';
import type { ErrorInfo, ReactNode } from 'react';

interface State {
  error: Error | null;
}

export default class ErrorBoundary extends Component<{ children: ReactNode }, State> {
  state: State = { error: null };

  static getDerivedStateFromError(error: Error): State {
    return { error };
  }

  componentDidCatch(error: Error, info: ErrorInfo) {
    console.error('[wepo] 页面渲染异常', error, info.componentStack);
  }

  render() {
    if (this.state.error) {
      return (
        <div className="crash">
          <span className="mono">WEPO / SYSTEM ERROR</span>
          <h1>页面遇到异常</h1>
          <p>当前操作未完成。刷新页面通常可以恢复，若持续出现请把错误信息反馈给管理员。</p>
          <pre>{this.state.error.message}</pre>
          <div className="row">
            <button className="btn btn-primary" onClick={() => location.reload()}>刷新页面</button>
            <button
              className="btn"
              onClick={() => {
                localStorage.removeItem('wepo.token');
                location.href = '/login';
              }}
            >
              返回登录
            </button>
          </div>
        </div>
      );
    }
    return this.props.children;
  }
}
