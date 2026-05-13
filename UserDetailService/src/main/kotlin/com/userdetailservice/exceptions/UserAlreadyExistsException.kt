package com.userdetailservice.exceptions

import java.util.UUID

class UserAlreadyExistsException(userId: UUID?) : RuntimeException("User with id $userId already exists")