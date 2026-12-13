// Nokta türleri. "alert" true olanlar sürüşte sesli uyarı verir.
export const TYPES = {
  camera: { label: 'Hız kamerası', icon: '📷', color: '#e5383b', alert: true },
  school: { label: 'Okul bölgesi', icon: '🏫', color: '#f4a261', alert: true },
  bump: { label: 'Kasis', icon: '〰️', color: '#e9c46a', alert: true },
  danger: { label: 'Tehlikeli yer', icon: '⚠️', color: '#ff7b00', alert: true },
  police: { label: 'Çevirme noktası', icon: '👮', color: '#4361ee', alert: true },
  light: { label: 'Trafik lambası', icon: '🚦', color: '#2ad18b', alert: false },
  home: { label: 'Ev', icon: '🏠', color: '#2a9d8f', alert: false },
  work: { label: 'İş', icon: '💼', color: '#264653', alert: false },
  friend: { label: 'Arkadaş', icon: '👋', color: '#8338ec', alert: false },
  place: { label: 'Diğer yer', icon: '📍', color: '#6c757d', alert: false },
};

export function typeOf(p) {
  return TYPES[p.type] || TYPES.place;
}
