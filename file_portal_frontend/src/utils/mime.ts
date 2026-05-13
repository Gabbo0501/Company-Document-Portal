// Utility: MIME type mapping and helper
export const MIME_TYPES: Record<string, string> = {
  // Text files
  txt: 'text/plain',
  text: 'text/plain',
  md: 'text/markdown',
  markdown: 'text/markdown',
  csv: 'text/csv',
  log: 'text/plain',
  conf: 'text/plain',
  cfg: 'text/plain',
  ini: 'text/plain',

  // Programming languages
  js: 'text/javascript',
  ts: 'text/typescript',
  jsx: 'text/jsx',
  tsx: 'text/tsx',
  json: 'application/json',
  xml: 'application/xml',
  html: 'text/html',
  htm: 'text/html',
  css: 'text/css',
  scss: 'text/x-scss',
  sass: 'text/x-sass',
  less: 'text/x-less',
  yaml: 'text/yaml',
  yml: 'text/yaml',
  py: 'text/x-python',
  java: 'text/x-java',
  kt: 'text/x-kotlin',
  c: 'text/x-c',
  cpp: 'text/x-c++',
  h: 'text/x-c',
  hpp: 'text/x-c++',
  cs: 'text/x-csharp',
  go: 'text/x-go',
  rs: 'text/x-rust',
  rb: 'text/x-ruby',
  php: 'text/x-php',
  sh: 'text/x-shellscript',
  bash: 'text/x-shellscript',
  sql: 'text/x-sql',

  // Documents
  pdf: 'application/pdf',
  doc: 'application/msword',
  docx: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  xls: 'application/vnd.ms-excel',
  xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  ppt: 'application/vnd.ms-powerpoint',
  pptx: 'application/vnd.openxmlformats-officedocument.presentationml.presentation',
  odt: 'application/vnd.oasis.opendocument.text',
  ods: 'application/vnd.oasis.opendocument.spreadsheet',
  odp: 'application/vnd.oasis.opendocument.presentation',
  rtf: 'application/rtf',

  // Images
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  gif: 'image/gif',
  bmp: 'image/bmp',
  webp: 'image/webp',
  svg: 'image/svg+xml',
  ico: 'image/x-icon',

  // Archives
  zip: 'application/zip',
  rar: 'application/x-rar-compressed',
  '7z': 'application/x-7z-compressed',
  tar: 'application/x-tar',
  gz: 'application/gzip',

  // Audio/Video
  mp3: 'audio/mpeg',
  wav: 'audio/wav',
  mp4: 'video/mp4',
  avi: 'video/x-msvideo',
  mkv: 'video/x-matroska',
  webm: 'video/webm'
}

/**
 * Get MIME type from file, using extension as fallback when browser returns empty or octet-stream
 */
export function getMimeType(file: File): string {
  // If browser detected a specific type (not generic octet-stream), use it
  if (file.type && file.type !== 'application/octet-stream') {
    return file.type
  }

  // Extract extension from filename
  const parts = file.name.split('.')
  if (parts.length > 1) {
    const ext = parts[parts.length - 1].toLowerCase()
    if (ext in MIME_TYPES) {
      return MIME_TYPES[ext]
    }
  }

  // Fallback to octet-stream
  return 'application/octet-stream'
}

/**
 * Normalize a user-provided content type or extension into a proper MIME type.
 * Examples:
 *  - "txt" -> "text/plain"
 *  - ".txt" -> "text/plain"
 *  - "text/plain" -> "text/plain"
 * Returns `undefined` when the input cannot be mapped.
 */
export function normalizeContentType(input?: string | null): string | undefined {
  if (!input) return undefined
  const v = input.trim().toLowerCase()

  // Already a mime like "type/subtype"
  if (v.includes('/')) return v

  // Strip leading dot
  const ext = v.startsWith('.') ? v.slice(1) : v

  // Direct ext -> mime mapping
  if (ext in MIME_TYPES) return MIME_TYPES[ext]

  // Try matching by subtype (e.g. 'plain' -> 'text/plain')
  for (const type of Object.values(MIME_TYPES)) {
    const subtype = type.split('/')[1].split('+')[0]
    if (subtype === ext) return type
  }

  return input
}

/**
 * Get a short extension label for a content-type or filename.
 * Prefer extension from filename if available, otherwise reverse-map from known MIME types,
 * finally fallback to the subtype portion of the MIME (e.g. "jpeg" from "image/jpeg").
 */
export function getExtensionFromMime(mime?: string | null, filename?: string): string {
  if (!mime && !filename) return '—'

  if (filename) {
    const parts = filename.split('.')
    if (parts.length > 1) {
      return parts[parts.length - 1].toLowerCase()
    }
  }

  if (mime) {
    // Try reverse lookup in MIME_TYPES (returns first matching extension)
    for (const [ext, type] of Object.entries(MIME_TYPES)) {
      if (type === mime) return ext
    }

    // Fallback: use subtype
    const parts = mime.split('/')
    if (parts.length > 1) return parts[1].split('+')[0]
    return mime
  }

  return '—'
}
