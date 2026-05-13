import { getDepartmentFiles } from '../API/api'
import FileTable from '../components/FileTable'

export default function DepartmentFilesPage(): JSX.Element {
  return (
    <FileTable
      title="Department Files"
      description="Review the documents available in your department and narrow the list with filters."
      fetcher={getDepartmentFiles}
      initialFilters={{}}
    />
  )
}

