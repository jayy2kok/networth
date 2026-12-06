import { Component } from 'react'

/**
 * Route-level error boundary (design.md §11.11): renders a recovery card
 * with Retry and Go home instead of a blank page when routing crashes.
 */
export default class ErrorBoundary extends Component {
  constructor(props) {
    super(props)
    this.state = { error: null }
  }

  static getDerivedStateFromError(error) {
    return { error }
  }

  componentDidCatch(error, info) {
    console.error('[ErrorBoundary]', error, info?.componentStack)
  }

  handleRetry = () => {
    this.setState({ error: null })
  }

  handleGoHome = () => {
    this.setState({ error: null })
    window.location.assign('/')
  }

  render() {
    const { error } = this.state
    const { children } = this.props
    if (!error) return children

    return (
      <div className="error-boundary" role="alert">
        <div className="error-boundary__title">Something went wrong</div>
        <p className="error-boundary__message">
          An unexpected error occurred while rendering this page. You can retry or return to the
          dashboard.
        </p>
        <div className="error-boundary__actions">
          <button type="button" className="btn btn-secondary" onClick={this.handleRetry}>
            Retry
          </button>
          <button type="button" className="btn btn-primary" onClick={this.handleGoHome}>
            Go home
          </button>
        </div>
      </div>
    )
  }
}
