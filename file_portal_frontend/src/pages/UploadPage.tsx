import TusUploader from '../components/TusUploader'
import PageHeader from '../components/PageHeader'

export default function UploadPage(): JSX.Element {
  return (
    <div className="vstack gap-3">
      <div className="card shadow-sm">
        <div className="card-body">
          <PageHeader
            title="Upload a New File"
            description="Drag and drop a document or pick it from your computer to add it to the portal."
            icon="cloud-upload"
          />
          <hr className="my-4" />
          <TusUploader />
        </div>
      </div>
    </div>
  )
}

