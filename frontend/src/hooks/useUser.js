import { useAuth } from '../context/AuthContext'

export function useUser() {
  const { user, loading, reloadUser } = useAuth()
  return { user, loading, reload: reloadUser }
}
