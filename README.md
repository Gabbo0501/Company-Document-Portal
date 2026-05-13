# A Microservices-based file management system

## Table of Contents

- [Overview](#overview)
- [Architecture](#architecture)
  - [FileService](#fileservice)
  - [UserDetailService](#userdetailservice)
  - [ApiGateway](#apigateway)
  - [AIProcessingService](#aiprocessingservice)
  - [Frontend](#frontend)
- [How to Run](#how-to-run)
  - [Prerequisites](#prerequisites) 
  - [Clone the Repository](#clone-the-repository)
  - [Run the Backend Services](#run-the-backend-services)
  - [Run the Frontend](#run-the-frontend)
- [Tests](#tests)
- [Test Users](#test-users)

## Overview

A *company* requires a system to **efficiently** manage internal **documents** and support **collaboration** among employees.  
The system must allow **secure** *uploading*, *organization*, *processing*, and *sharing* of documents within the organization.

The system is used by several kinds of users:

- **Admins**: Global system control, user and category management, full access to all documents, and monitoring of system behavior.
- **Managers**: Operate within a department, managing departmental documents and spaces.
- **Staff**: Create and manage personal documents and access departmental or explicitly shared documents.

Through a **user-friendly front-end**, users of the system should have access to the
following functionalities:

1. **Document upload** 
    - Upload documents using a resumable upload mechanism
    - Supported file types include at least PDF, DOCX, video and image 

2. **Metadata management**
   - Associate metadata with documents, such as title, category, tags, description, and summary
   - Manage multiple immutable versions of the same document

3. **Document access and sharing**
   - View, download, and manage documents according to roles and permissions
   - Share documents with other users, with explicit access rules
   - Enforce **access control** based on roles, ownership, department, and sharing relationships

4. **Search and retrieval**
   - Search and filter documents based on metadata and access permissions
   - Preview documents when feasible or download them for local use

5. **Automated document processing**
   - Execute background processing on documents after upload, such as automatic metadata generation or classification
   - Background processing must not block user-facing operations
   - The system must expose the status and outcome of such processing

6. **Monitoring and evaluation**
   - Monitor the execution of background and AI-based processing pipelines
     - Track processing status, failures, retries, and execution times
   - Provide traceability between documents, processing events, and generated outputs
   - Support evaluation and validation of automatically generated metadata
   - Expose system and AI-related metrics to administrators, including usage and performance indicators
   - Allow manual intervention on automated processing when required(e.g. re-execution or override)

## Architecture

The system is designed as a microservices-based architecture, with the following components:

1. ### **FileService**
   - Manages file uploads, metadata, versioning, and sharing
   - Implements the TUS protocol for resumable uploads.
   - Interacts with PostgreSQL for metadata storage, file versions and file shares; and MinIO for binary storage
   
2. ### **UserDetailService**
   - Manages user-specific details and attributes
   - Provides user information to other services as needed

3. ### **ApiGateway**
   - Acts as a single entry point for client requests 
   - Handles routing, authentication, and authorization 
   - Forwards requests to the appropriate microservices 
   - Validates JWT tokens issued by Keycloak 
   - Propagates the JWT tokens to downstream services for further authorization checks

4. ### **AIProcessingService**
   - Consumes file-upload.completed events from Kafka
   - Downloads file content from FileService
   - Uses Generative AI (via Spring AI) to extract metadata: summary, tags, and sensitivity level
   - Sends the generated metadata back to FileService
   - Implements robust error handling with exponential backoff retries

5. ### **Frontend**
   - A React-based Single Page Application (SPA) built with Vite 
   - Provides a user-friendly interface for file management
   - Supports resumable file uploads using the TUS protocol
   - Displays real-time AI processing status and generated metadata
   - Handles user authentication and role-based access control

They cooperate in the following way:  
![Architecture](/images/architecture.png)

## How to Run

1. ### Prerequisites
    - Git
    - Java 21
    - Docker Desktop (or simply Docker)
    - Node.js and npm

2. ### Clone the Repository
    ```bash
    git clone https://github.com/polito-WAII-2026/final-project-g03.git
   ```

3. ### Run the Backend Services
    - Run all the required containers:
      ```bash
      cd docker/wa2_project
      docker-compose up -d
      ```

      Make sure to have Docker Desktop installed and running on your machine. Make sure that the [bash script](./docker/wa2_project/init-multiple-databases.sh) has execution permissions:
      ```bash
      chmod +x init-multiple-databases.sh
        ```
      and make sure it has the format mode set to LF (not CRLF), otherwise it will not run properly.

    - Run the services:
      - Use the following commands from the root of the project to run the services:
        ```bash
        cd ApiGateway
        ./gradlew bootRun
        ```
        ```bash
        cd FileService
        ./gradlew bootRun
        ```
        ```bash
        cd UserDetailService
        ./gradlew bootRun
        ```
        ```bash
        cd AIProcessingService
        ./gradlew bootRun
        ```
        Or you can use the `Run Configurations` in IntelliJ to run them.  
      - `ApiGateway`:
        - The service will be available at http://localhost:8080
        - An API documentation is available at http://localhost:8080/swagger-ui.html
      - `FileService`:
        - The service will be available at http://localhost:8081
        - An API documentation is available at http://localhost:8081/swagger-ui.html
      - `UserDetailService`:
        - The service will be available at http://localhost:8082
        - An API documentation is available at http://localhost:8082/swagger-ui.html
      - `AIProcessingService`:
        - The service will be available at http://localhost:8083
        - An API documentation is available at http://localhost:8083/swagger-ui.html
    
    - Access the databases:
      - You can use the Database tab in IntelliJ to connect to the PostgreSQL databases
      - `FileService` database:
        - host: `localhost`
        - port: `5432`
        - database: `file_service_db`
        - username: `file_user`
        - password: `file_pass`
      - `UserDetailService` database:
        - host: `localhost`
        - port: `5432`
        - database: `user_service_db`
        - username: `user_user`
        - password: `user_pass`
      - `AIProcessingService` database:
          - host: `localhost`
          - port: `5432`
          - database: `ai_service_db`
          - username: `ai_user`
          - password: `ai_pass`
   
    - Access MinIO console:
      - Open your browser and navigate to http://localhost:9001
      - Use the following credentials:
        - Username: `minioadmin`
        - Password: `minioadmin`

   - Access Keycloak console:
       - Open your browser and navigate to http://localhost:9090
       - Use the following credentials:
           - Username: `admin`
           - Password: `password`

   - Access Kafka console:
       - Open your browser and navigate to http://localhost:8090

   - Access Langfuse console:
     - Open your browser and navigate to http://localhost:3000
     - Use the following credentials:
       - Email: `admin@admin.com`
       - Password: `admin_admin`

   - Access Grafana console:
       - Open your browser and navigate to http://localhost:3001

   - Access Prometheus console:
       - Open your browser and navigate to http://localhost:9091

   - Access Jaeger console:
       - Open your browser and navigate to http://localhost:16686

4. ### Run the Frontend
    You can run the frontend in two common ways depending on your needs

    - Development (live reload)
        
      - From the frontend directory:
        ```bash
        cd file_portal_frontend
        npm install
        npm run dev
        ```
        The frontend will be available at http://localhost:5173

    - Production (served by the ApiGateway)
      - From the frontend directory:
        ```bash
        cd file_portal_frontend
        npm install
        npm run build
        ```
      - Copy the content of `dist` folder inside `ApiGateway/src/main/resources/static/ui`
      - Start or restart the `ApiGateway` so the built SPA is served under `/ui` (the gateway serves the app at http://localhost:8080/ui/).

## Tests

### Backend Services
The application includes unit, integration and E2E test suites for the backend services. You can run the tests using the following commands:

- For `FileService`:
  ```bash
  cd FileService
  ./gradlew test
  ```
- For `UserDetailService`:
  ```bash
  cd UserDetailService
  ./gradlew test
  ```
- For `ApiGateway`:
  ```bash
  cd ApiGateway
  ./gradlew test
  ```
- For `AIProcessingService`:
  ```bash
  cd AIProcessingService
  ./gradlew test
  ```

Or you can use the `Run Configurations` in IntelliJ to run the tests for each service.    
The coverage reports will be generated in the `build/reports/jacoco/test/html` folder of each service, 
and can be accessed by running the `index.html` file on a browser.

### Frontend Services
The project also includes a suite of E2E tests using Playwright to validate core business flows.

- To **run the tests**, navigate to the frontend directory and execute:
  ```bash
  cd file_portal_frontend
  npx playwright test
  ```
- To **view the report**, open:
  ```bash
  npx playwright show-report
  ```

## Test Users

The application has already some predefined users:

- **Admin**
  - username: `admin`
  - password: `admin`
 
- **Manager**
  - username: `manager`
  - password: `manager`
 
- **Staff**
  - username: `staff`
  - password: `staff`


# Contributors
Project made by:
- Gabriele Mondino
- Elena Lubrano
- Stefano Gaspardone
- Lorenzo Pelosi