import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ConversationZone } from '../features/conversation/ConversationZone'
import { CopilotZone } from '../features/copilot/CopilotZone'
import { ProfileZone } from '../features/profile/ProfileZone'

type Tab = 'conversation' | 'copilot' | 'profile'

export function AppLayout() {
  const { t } = useTranslation()
  const [activeTab, setActiveTab] = useState<Tab>('conversation')

  return (
    <div className="app-layout">
      <header className="app-header">
        <h1>{t('app.title')}</h1>
        <nav className="tab-nav">
          {(['conversation', 'copilot', 'profile'] as Tab[]).map((tab) => (
            <button
              key={tab}
              className={activeTab === tab ? 'active' : ''}
              onClick={() => setActiveTab(tab)}
            >
              {t(`nav.${tab}`)}
            </button>
          ))}
        </nav>
      </header>

      <main className="app-zones">
        <section className={`zone ${activeTab === 'conversation' ? 'active' : ''}`}>
          <ConversationZone />
        </section>
        <section className={`zone ${activeTab === 'copilot' ? 'active' : ''}`}>
          <CopilotZone />
        </section>
        <section className={`zone ${activeTab === 'profile' ? 'active' : ''}`}>
          <ProfileZone />
        </section>
      </main>
    </div>
  )
}
