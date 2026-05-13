import FileTable from '../components/FileTable'
import { getAllFiles } from '../API/api'

export default function AllFilesPage(): JSX.Element {
  return (
    <FileTable
      title="All Files"
      description="Explore the complete document repository and filter results across departments."
      fetcher={getAllFiles}
      initialFilters={{}}
      showDepartmentFilter={true}
    />
  )
}

