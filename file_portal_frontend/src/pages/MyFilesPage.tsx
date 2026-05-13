import FileTable from '../components/FileTable'
import {getMyFiles} from '../API/api'
import {useAuth} from '../auth/AuthContext'

export default function MyFilesPage(): JSX.Element {
    const {user} = useAuth()
    const isManager = user?.role === 'MANAGER'
    return (
        <FileTable
            title={isManager ? "Department Files" : "My Files"}
            description={isManager
                ? "Browse documents from your department and organization."
                : "Access the files you own, refine the list quickly, and jump into details."}
            fetcher={getMyFiles}
            initialFilters={{
                organization: isManager ? user?.organization : undefined,
                department: isManager ? user?.department : undefined
            }}
            showDepartmentFilter={isManager}
        />
    )
}

