# -Distributed-url-shortener-service
Spring Boot-based URL shortening service featuring REST APIs, Redis caching, rate limiting, database persistence, and exception handling.

# Scalable URL Shortener Service

A Java and Spring Boot backend service designed for efficient URL shortening, fast redirection, and API traffic management.

## Problem Statement

Traditional URL shortening systems face engineering challenges involving database latency, concurrent requests, and API abuse.

This project explores backend engineering techniques to address these challenges.

## Planned Features

- RESTful API architecture
- Unique short URL generation
- Redis-based caching
- API rate limiting
- Database persistence
- Global exception handling
- Layered application architecture

## Technology Stack

- Java
- Spring Boot
- Spring Data JPA
- Redis
- Maven
- REST APIs

## Application Architecture

```text
Client
  |
REST Controller
  |
Service Layer
  |
Cache / Repository Layer
  |
Database
```

## Engineering Concepts

- Separation of concerns
- Dependency injection
- Cache optimization
- Request lifecycle management
- Database access patterns
- Backend scalability

## Project Status

Under development.

## Acknowledgements

Based on the open-source [Scalable URL Shortener](https://github.com/Jay-Lokhande/scalable-url-shortener) project. Original attribution and licensing will be retained.

