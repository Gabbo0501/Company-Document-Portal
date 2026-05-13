package com.userdetailservice.exceptions

import java.util.UUID

class UserNotFoundException(userId: UUID) : RuntimeException("User with id $userId not found")
