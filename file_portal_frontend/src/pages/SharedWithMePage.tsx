import {useState} from 'react'
import {getSharedFiles} from '../API/api'
import FileTable from '../components/FileTable'

export default function SharedWithMePage(): JSX.Element {
    const [error] = useState<string | null>(null)

    return (
        <div className="vstack gap-3">
            {error && <div className="alert alert-danger">{error}</div>}
            <FileTable
                title="Shared With Me"
                description="See the files other users shared with you."
                headerIcon="share"
                fetcher={getSharedFiles}
                showShareActions={false}
            />
        </div>
    )
}