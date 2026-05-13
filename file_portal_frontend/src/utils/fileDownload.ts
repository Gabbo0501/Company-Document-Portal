import { downloadFile } from '../API/api'

export async function handleFileDownload(fileId: string): Promise<void> {
  try {
    const { blob, filename } = await downloadFile(fileId)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')

    a.href = url
    a.download = filename || 'download'
    document.body.appendChild(a)
    a.click()
    a.remove()

    setTimeout(() => URL.revokeObjectURL(url), 10000)
  } catch (e) {
    throw new Error((e as Error).message || 'Failed to download file')
  }
}

