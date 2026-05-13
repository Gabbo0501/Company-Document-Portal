import 'bootstrap/dist/css/bootstrap.min.css'
import './styles/theme.css'
import { Route, Routes } from 'react-router'
import UploadPage from './pages/UploadPage'
import MyFilesPage from './pages/MyFilesPage'
import DepartmentFilesPage from './pages/DepartmentFilesPage'
import SharedWithMePage from './pages/SharedWithMePage'
import FileDetailPage from './pages/FileDetailPage'
import LandingPage from './pages/LandingPage'
import NotFoundPage from './pages/NotFoundPage'
import { AuthProvider, useAuth } from './auth/AuthContext'
import Navbar from './components/Navbar'
import AllFilesPage from './pages/AllFilesPage'
import AllUsersPage from './pages/AllUsersPage'
import CreateUserPage from './pages/CreateUserPage'
import EditUserPage from './pages/EditUserPage'
import AiQueryPage from './pages/AiQueryPage'
import AiInsightsPage from './pages/AiInsightsPage'

function Layout(): JSX.Element {
  const { isAdmin, isManager, isStaff } = useAuth()
  return (
    <div>
      <Navbar />
      <main className="container py-4">
        <Routes>
          {isAdmin() ? (
            <>
              <Route path="/ui/" element={<AllFilesPage />} />
              <Route path="/ui/users" element={<AllUsersPage />} />
              <Route path="/ui/users/create" element={<CreateUserPage />} />
              <Route path="/ui/users/:id/edit" element={<EditUserPage />} />
              <Route path="/ui/files/:id" element={<FileDetailPage />} />
              <Route path="/ui/ai" element={<AiQueryPage />} />
              <Route path="/ui/ai-insights" element={<AiInsightsPage />} />
            </>
          ) : isManager() ? (
            <>
              <Route path="/ui/" element={<MyFilesPage />} />
              <Route path="/ui/department" element={<DepartmentFilesPage />} />
              <Route path="/ui/upload" element={<UploadPage />} />
              <Route path="/ui/files/:id" element={<FileDetailPage />} />
              <Route path="/ui/ai" element={<AiQueryPage />} />
            </>
          ) : isStaff() ? (
            <>
              <Route path="/ui/" element={<MyFilesPage />} />
              <Route path="/ui/department" element={<DepartmentFilesPage />} />
              <Route path="/ui/upload" element={<UploadPage />} />
              <Route path="/ui/files/:id" element={<FileDetailPage />} />
              <Route path="/ui/shared" element={<SharedWithMePage />} />
              <Route path="/ui/ai" element={<AiQueryPage />} />
            </>
          ): (
            <>
              <Route path="/ui/" element={<LandingPage />} />
            </>
          )}
          <Route path="*" element={<NotFoundPage />} />
        </Routes>
      </main>
    </div>
  )
}

export default function App(): JSX.Element {
  return (
    <AuthProvider>
      <Layout />
    </AuthProvider>
  )
}

