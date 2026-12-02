import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import App from './App'
import { AuthProvider } from './features/auth/AuthProvider'
import { PresenceProvider } from './features/presence/PresenceProvider'
import { RealtimeProvider } from './features/realtime/RealtimeProvider'
import './index.css'

createRoot(document.getElementById('root')!).render(
    <StrictMode>
        <BrowserRouter>
            <AuthProvider>
                <RealtimeProvider>
                    <PresenceProvider>
                        <App />
                    </PresenceProvider>
                </RealtimeProvider>
            </AuthProvider>
        </BrowserRouter>
    </StrictMode>,
)