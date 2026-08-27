import { useTranslation } from 'react-i18next'
import { useAuthStore } from '../../store/authStore'
import { useWsStore } from '../../store/wsStore'

export function ProfileZone() {
  const { t, i18n } = useTranslation()
  const userId = useAuthStore((state) => state.userId)
  const clear = useAuthStore((state) => state.clear)
  const connected = useWsStore((state) => state.connected)

  return (
    <div className="profile-zone">
      <h2>{t('profile.heading')}</h2>

      <div className="profile-field">
        <span className="label">{t('profile.userId')}</span>
        <span className="value">{userId}</span>
      </div>

      <div className="profile-field">
        <span className="label">{t('profile.connection')}</span>
        <span className={`value connection ${connected ? 'connected' : 'disconnected'}`}>
          {connected ? t('profile.connected') : t('profile.disconnected')}
        </span>
      </div>

      <div className="profile-field">
        <span className="label">{t('profile.language')}</span>
        <select value={i18n.language} onChange={(event) => i18n.changeLanguage(event.target.value)}>
          <option value="es">Español</option>
          <option value="en">English</option>
        </select>
      </div>

      <button className="logout-button" onClick={clear}>
        {t('nav.logout')}
      </button>
    </div>
  )
}
