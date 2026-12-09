export interface CityPreset {
  readonly name: string;
  readonly region: string;
  readonly lat: number;
  readonly lon: number;
  readonly zone: number;
}

/** 常用国内与海外城市经纬度表（含标准时区） */
export const CITIES: readonly CityPreset[] = [
  // 直辖市 & 特别行政区
  { name: '北京', region: '直辖市', lat: 39.9042, lon: 116.4074, zone: 8 },
  { name: '上海', region: '直辖市', lat: 31.2304, lon: 121.4737, zone: 8 },
  { name: '天津', region: '直辖市', lat: 39.0842, lon: 117.201, zone: 8 },
  { name: '重庆', region: '直辖市', lat: 29.563, lon: 106.5516, zone: 8 },
  { name: '香港', region: '特别行政区', lat: 22.3193, lon: 114.1694, zone: 8 },
  { name: '澳门', region: '特别行政区', lat: 22.1987, lon: 113.5439, zone: 8 },
  { name: '台北', region: '台湾', lat: 25.033, lon: 121.5654, zone: 8 },
  { name: '高雄', region: '台湾', lat: 22.6273, lon: 120.3014, zone: 8 },

  // 华东
  { name: '杭州', region: '浙江', lat: 30.2741, lon: 120.1551, zone: 8 },
  { name: '宁波', region: '浙江', lat: 29.8683, lon: 121.544, zone: 8 },
  { name: '温州', region: '浙江', lat: 27.9938, lon: 120.6994, zone: 8 },
  { name: '南京', region: '江苏', lat: 32.0603, lon: 118.7969, zone: 8 },
  { name: '苏州', region: '江苏', lat: 31.2989, lon: 120.5853, zone: 8 },
  { name: '无锡', region: '江苏', lat: 31.4912, lon: 120.3119, zone: 8 },
  { name: '合肥', region: '安徽', lat: 31.8206, lon: 117.2272, zone: 8 },
  { name: '福州', region: '福建', lat: 26.0745, lon: 119.2965, zone: 8 },
  { name: '厦门', region: '福建', lat: 24.4798, lon: 118.0894, zone: 8 },
  { name: '泉州', region: '福建', lat: 24.8741, lon: 118.6757, zone: 8 },
  { name: '南昌', region: '江西', lat: 28.6829, lon: 115.8582, zone: 8 },
  { name: '济南', region: '山东', lat: 36.6512, lon: 117.1201, zone: 8 },
  { name: '青岛', region: '山东', lat: 36.0671, lon: 120.3826, zone: 8 },
  { name: '烟台', region: '山东', lat: 37.4638, lon: 121.4479, zone: 8 },

  // 华南
  { name: '广州', region: '广东', lat: 23.1291, lon: 113.2644, zone: 8 },
  { name: '深圳', region: '广东', lat: 22.5431, lon: 114.0579, zone: 8 },
  { name: '佛山', region: '广东', lat: 23.0215, lon: 113.1214, zone: 8 },
  { name: '东莞', region: '广东', lat: 23.0207, lon: 113.7518, zone: 8 },
  { name: '珠海', region: '广东', lat: 22.271, lon: 113.5767, zone: 8 },
  { name: '南宁', region: '广西', lat: 22.817, lon: 108.3665, zone: 8 },
  { name: '桂林', region: '广西', lat: 25.2736, lon: 110.29, zone: 8 },
  { name: '海口', region: '海南', lat: 20.044, lon: 110.1983, zone: 8 },
  { name: '三亚', region: '海南', lat: 18.2528, lon: 109.512, zone: 8 },

  // 华中 & 华北
  { name: '武汉', region: '湖北', lat: 30.5928, lon: 114.3055, zone: 8 },
  { name: '长沙', region: '湖南', lat: 28.2282, lon: 112.9388, zone: 8 },
  { name: '郑州', region: '河南', lat: 34.7466, lon: 113.6253, zone: 8 },
  { name: '洛阳', region: '河南', lat: 34.6197, lon: 112.454, zone: 8 },
  { name: '石家庄', region: '河北', lat: 38.0428, lon: 114.5149, zone: 8 },
  { name: '太原', region: '山西', lat: 37.8706, lon: 112.5489, zone: 8 },
  { name: '呼和浩特', region: '内蒙古', lat: 40.8426, lon: 111.7492, zone: 8 },

  // 西南 & 西北
  { name: '成都', region: '四川', lat: 30.5728, lon: 104.0668, zone: 8 },
  { name: '绵阳', region: '四川', lat: 31.4675, lon: 104.6796, zone: 8 },
  { name: '贵阳', region: '贵州', lat: 26.647, lon: 106.6302, zone: 8 },
  { name: '昆明', region: '云南', lat: 24.8801, lon: 102.8329, zone: 8 },
  { name: '大理', region: '云南', lat: 25.6065, lon: 100.2676, zone: 8 },
  { name: '拉萨', region: '西藏', lat: 29.65, lon: 91.1, zone: 8 },
  { name: '西安', region: '陕西', lat: 34.3416, lon: 108.9398, zone: 8 },
  { name: '兰州', region: '甘肃', lat: 36.0611, lon: 103.8343, zone: 8 },
  { name: '西宁', region: '青海', lat: 36.6171, lon: 101.7782, zone: 8 },
  { name: '银川', region: '宁夏', lat: 38.4872, lon: 106.2309, zone: 8 },
  { name: '乌鲁木齐', region: '新疆', lat: 43.8256, lon: 87.6168, zone: 8 },

  // 东北
  { name: '沈阳', region: '辽宁', lat: 41.8057, lon: 123.4315, zone: 8 },
  { name: '大连', region: '辽宁', lat: 38.914, lon: 121.6147, zone: 8 },
  { name: '长春', region: '吉林', lat: 43.8171, lon: 125.3235, zone: 8 },
  { name: '哈尔滨', region: '黑龙江', lat: 45.8038, lon: 126.535, zone: 8 },

  // 海外常用城市
  { name: '新加坡', region: '海外', lat: 1.3521, lon: 103.8198, zone: 8 },
  { name: '吉隆坡', region: '海外', lat: 3.139, lon: 101.6869, zone: 8 },
  { name: '东京', region: '海外', lat: 35.6762, lon: 139.6503, zone: 9 },
  { name: '首尔', region: '海外', lat: 37.5665, lon: 126.978, zone: 9 },
  { name: '悉尼', region: '海外', lat: -33.8688, lon: 151.2093, zone: 10 },
  { name: '墨尔本', region: '海外', lat: -37.8136, lon: 144.9631, zone: 10 },
  { name: '伦敦', region: '海外', lat: 51.5072, lon: -0.1276, zone: 0 },
  { name: '巴黎', region: '海外', lat: 48.8566, lon: 2.3522, zone: 1 },
  { name: '纽约', region: '海外', lat: 40.7128, lon: -74.006, zone: -5 },
  { name: '旧金山', region: '海外', lat: 37.7749, lon: -122.4194, zone: -8 },
  { name: '洛杉矶', region: '海外', lat: 34.0522, lon: -118.2437, zone: -8 },
  { name: '温哥华', region: '海外', lat: 49.2827, lon: -123.1207, zone: -8 },
];

export function findNearestCity(lat: number, lon: number): CityPreset | null {
  let best: CityPreset | null = null;
  let bestDist = Infinity;
  for (const c of CITIES) {
    const d = Math.hypot(c.lat - lat, c.lon - lon);
    if (d < bestDist) {
      bestDist = d;
      best = c;
    }
  }
  return bestDist < 1.5 ? best : null;
}
