export interface Sample {
  name: string
  file: string
  category: string
  tags: string[]
  source?: string
  sourceUrl?: string
}
function nasa(id: string, name: string, category: string, tags: string[]): Sample {
  return {
    name,
    category,
    tags,
    file: id + '.jpg',
    source: 'NASA 影像库',
    sourceUrl: 'https://images.nasa.gov/details/' + id,
  }
}
export const samples: Sample[] = [
  nasa('PIA01322', '星云深处', '星空', ['星云', '橙色']),
  {
    name: '山间小屋',
    file: 'original.png',
    category: '插画',
    tags: ['AI 改色', 'AI 扩图', '风景'],
  },
  nasa('PIA00342', '地月同框', '行星', ['地球', '月球']),
  nasa('PIA21465', '岩层纹理', '地貌', ['纹理', '灰色']),
  nasa('PIA12348', '银河之心', '星空', ['银河', '紫色']),
  nasa('PIA00405', '满月', '行星', ['月球', '灰色']),
  {
    name: '描金咖啡杯',
    file: 'coffee1.jpg',
    category: '静物',
    tags: ['陶瓷', '咖啡'],
    source: 'LACMA · Fæ · 公有领域',
    sourceUrl: 'https://www.flickr.com/photos/50398299@N08/16258842100',
  },
  nasa('PIA16884', '星光之环', '星空', ['星云', '粉色']),
]
export const variants = [
  { label: '原图', file: 'original.png' },
  { label: 'AI 改色', file: 'edited.png' },
  { label: 'AI 扩图', file: 'expanded.png' },
]
export const sampleUrl = (file: string) => '/gallery-examples/' + file
