/*
 * jas-back CI/CD : push → 빌드 · 테스트 → 이미지 → (main) 배포
 * 준비 : Multibranch Pipeline, JDK 'jdk17', docker 연결
 * Credentials(Secret text) : jas-db-password, jas-jwt-secret, jas-mcp-token
 */
pipeline {
    agent any

    tools {
        jdk 'jdk17'
    }

    // push 감지 (webhook 없으면 2분마다 확인)
    triggers {
        pollSCM('H/2 * * * *')
    }

    options {
        disableConcurrentBuilds()
        buildDiscarder(logRotator(numToKeepStr: '20'))
        timeout(time: 30, unit: 'MINUTES')
    }

    environment {
        // 서버 주소 (jas-front 와 같은 값)
        PUBLIC_HOST    = 'localhost'
        IMAGE_NAME     = 'jas-back'
        CONTAINER_NAME = 'jas-back'
        APP_PORT       = '8072'
        DOCKER_NETWORK = 'jas-net'
        MCP_URL        = 'http://jas-mcp:8000'
        // CORS · STOMP 허용 주소
        ALLOWED_ORIGINS = "http://${PUBLIC_HOST}:8073"
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                script {
                    env.GIT_SHORT = sh(script: 'git rev-parse --short HEAD', returnStdout: true).trim()
                    env.IMAGE_TAG = "${env.BUILD_NUMBER}-${env.GIT_SHORT}"
                }
            }
        }

        stage('Build & Test') {
            steps {
                withCredentials([
                    string(credentialsId: 'jas-db-password', variable: 'JAS_DB_PASSWORD'),
                    string(credentialsId: 'jas-jwt-secret', variable: 'JAS_JWT_SECRET'),
                ]) {
                    sh '''
                        chmod +x gradlew
                        ./gradlew --no-daemon clean build
                    '''
                }
            }
            post {
                always {
                    junit allowEmptyResults: true, testResults: 'build/test-results/test/*.xml'
                }
            }
        }

        stage('Docker Build') {
            steps {
                sh '''
                    docker build -t "$IMAGE_NAME:$IMAGE_TAG" .
                '''
            }
        }

        stage('Deploy') {
            when {
                anyOf {
                    branch 'main'
                    expression { env.GIT_BRANCH == 'origin/main' || env.GIT_BRANCH == 'main' }
                }
            }
            steps {
                withCredentials([
                    string(credentialsId: 'jas-db-password', variable: 'JAS_DB_PASSWORD'),
                    string(credentialsId: 'jas-jwt-secret', variable: 'JAS_JWT_SECRET'),
                    string(credentialsId: 'jas-mcp-token', variable: 'JAS_MCP_TOKEN'),
                ]) {
                    // -e 이름만 : 값이 명령줄 · 로그에 안 남음
                    sh '''
                        docker network inspect "$DOCKER_NETWORK" > /dev/null 2>&1 || docker network create "$DOCKER_NETWORK"
                        docker rm -f "$CONTAINER_NAME" > /dev/null 2>&1 || true
                        docker run -d --name "$CONTAINER_NAME" \
                            --restart unless-stopped \
                            --network "$DOCKER_NETWORK" \
                            -p "$APP_PORT:8072" \
                            -e JAS_DB_PASSWORD -e JAS_JWT_SECRET -e JAS_MCP_TOKEN \
                            -e JAS_MCP_URL="$MCP_URL" \
                            -e JAS_CHAT_ALLOWED_ORIGINS="$ALLOWED_ORIGINS" \
                            "$IMAGE_NAME:$IMAGE_TAG"
                    '''
                }
                // 기동 확인 (최대 90초)
                sh '''
                    for i in $(seq 1 30); do
                        if docker logs "$CONTAINER_NAME" 2>&1 | grep -q "Started JasBackApplication"; then
                            echo "jas-back 기동 완료 ($IMAGE_NAME:$IMAGE_TAG)"; exit 0
                        fi
                        if [ "$(docker inspect -f '{{.State.Running}}' "$CONTAINER_NAME")" != "true" ]; then break; fi
                        sleep 3
                    done
                    docker logs --tail 80 "$CONTAINER_NAME"
                    exit 1
                '''
                // 배포 성공한 이미지만 latest
                sh 'docker tag "$IMAGE_NAME:$IMAGE_TAG" "$IMAGE_NAME:latest"'
            }
        }
    }

    post {
        always {
            sh 'docker image prune -f > /dev/null 2>&1 || true'
        }
    }
}
