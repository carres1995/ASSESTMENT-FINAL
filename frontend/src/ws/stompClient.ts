import { Client, type IMessage, type StompSubscription } from '@stomp/stompjs'
import { useWsStore } from '../store/wsStore'
import type { MessageEvent as ChannelMessageEvent } from '../types'

let client: Client | null = null
const subscriptions = new Map<string, StompSubscription>()

function wsUrl(): string {
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocol}//${window.location.host}/ws`
}

export function connectStomp(accessToken: string): void {
  if (client?.active) {
    return
  }
  client = new Client({
    brokerURL: wsUrl(),
    connectHeaders: { Authorization: `Bearer ${accessToken}` },
    reconnectDelay: 3000,
    onConnect: () => useWsStore.getState().setConnected(true),
    onDisconnect: () => useWsStore.getState().setConnected(false),
    onWebSocketClose: () => useWsStore.getState().setConnected(false),
  })
  client.activate()
}

export function disconnectStomp(): void {
  subscriptions.forEach((sub) => sub.unsubscribe())
  subscriptions.clear()
  client?.deactivate()
  client = null
  useWsStore.getState().setConnected(false)
}

export function subscribeToChannel(
  channelId: string,
  onEvent: (event: ChannelMessageEvent) => void,
): () => void {
  const destination = `/topic/channel/${channelId}`
  const attach = () => {
    if (!client?.connected || subscriptions.has(channelId)) {
      return
    }
    const sub = client.subscribe(destination, (frame: IMessage) => {
      onEvent(JSON.parse(frame.body) as ChannelMessageEvent)
    })
    subscriptions.set(channelId, sub)
  }

  attach()
  if (client) {
    const previousOnConnect = client.onConnect
    client.onConnect = (frame) => {
      previousOnConnect?.(frame)
      attach()
    }
  }

  return () => {
    subscriptions.get(channelId)?.unsubscribe()
    subscriptions.delete(channelId)
  }
}
