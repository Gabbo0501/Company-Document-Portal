import UserTable from '../components/UserTable'
import { listUsers } from '../API/api'

export default function AllUsersPage(): JSX.Element {
  return (
    <UserTable
      title="All Users"
      description="Manage user accounts, inspect roles, and apply filters across the directory."
      fetcher={listUsers}
      initialFilters={{}}
    />
  )
}
