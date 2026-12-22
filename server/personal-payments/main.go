package main

import (
	"context"
	"errors"
	"log"
	"net"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"
)

func envOr(name, fallback string) string {
	if value := os.Getenv(name); value != "" {
		return value
	}
	return fallback
}

func main() {
	if err := run(); err != nil {
		log.Print(err.Error())
		os.Exit(1)
	}
}

func run() error {
	if len(os.Args) == 2 && os.Args[1] == "healthcheck" {
		return healthcheck()
	}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	db := os.Getenv("DATABASE_URL")
	if db == "" {
		return errors.New("DATABASE_URL is required")
	}
	initCtx, cancel := context.WithTimeout(ctx, 30*time.Second)
	defer cancel()
	if len(os.Args) > 1 {
		if len(os.Args) != 2 || (os.Args[1] != "migrate" && os.Args[1] != "--migrate") {
			return errors.New("expected no arguments or migrate")
		}
		if migratePostgres(initCtx, db) != nil {
			return errors.New("database migration failed")
		}
		return nil
	}
	issuer := os.Getenv("AUTH_ISSUER")
	auth, err := newAuthService(envOr("AUTH_USER_URL", issuer+"/user"), issuer,
		os.Getenv("FINANCEPRO_PERSONAL_OWNER_EMAIL"), os.Getenv("ALLOW_LOOPBACK_TEST_AUTH") == "1")
	if err != nil {
		return err
	}
	store, err := openPostgres(initCtx, db)
	if err != nil {
		return errors.New("payment database is unavailable or not migrated")
	}
	defer store.Close()
	var backups backupStore
	var queue *queueEncryption
	if key := os.Getenv("FINANCEPRO_BACKUP_KEY"); key != "" {
		queue, err = newQueueCipher(key)
		if err != nil {
			return err
		}
		backups, err = openBackups(initCtx, store, key)
		if err != nil {
			return errors.New("backup storage, grants or encryption key unavailable")
		}
	}
	// A process-wide OpenAI key is never a default for an unconfigured account.
	managed := managedOpenAI{ownerID: os.Getenv("FINANCEPRO_OPENAI_OWNER_ID"), key: os.Getenv("OPENAI_API_KEY")}
	if managed.ownerID != "" && (!validID(managed.ownerID) || managed.key == "") {
		return errors.New("managed OpenAI access requires an owner ID and key")
	}
	if managed.ownerID != "" && queue == nil {
		return errors.New("a persistent encryption key is required for the payment queue")
	}
	service := &api{store: store, owner: auth.verify, ready: store.Ping, wake: make(chan struct{}, 1),
		live: &liveService{store: store}, backups: backups, evaluationPath: os.Getenv("MODEL_EVALUATION_REPORT")}
	if queue != nil {
		if err := store.checkLiveSchema(initCtx); err != nil {
			return errors.New("payment migrations and runtime grants are required")
		}
		service.providers = newProviderSettings(store, queue, managed)
		service.messages = &messageService{store: store, queue: queue, providers: service.providers}
	}
	cancel()
	workerCtx, cancelWorker := context.WithCancel(ctx)
	workerDone := make(chan struct{})
	go func() { defer close(workerDone); runWorker(workerCtx, store, service.wake) }()
	messageDone := make(chan struct{})
	go func() {
		defer close(messageDone)
		if service.messages != nil {
			service.messages.run(workerCtx)
		}
	}()
	defer func() { cancelWorker(); <-workerDone; <-messageDone }()
	srv := &http.Server{Addr: envOr("LISTEN_ADDR", ":8080"), Handler: service.handler(), ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout: 12 * time.Second, WriteTimeout: 60 * time.Second, IdleTimeout: 60 * time.Second, MaxHeaderBytes: 16 * 1024,
	}
	done := make(chan error, 1)
	go func() { done <- srv.ListenAndServe() }()
	log.Print("personal payment service started")
	select {
	case <-ctx.Done():
		closeCtx, finish := context.WithTimeout(context.Background(), 10*time.Second)
		defer finish()
		if srv.Shutdown(closeCtx) != nil {
			return errors.New("HTTP shutdown timed out")
		}
		return nil
	case err := <-done:
		if !errors.Is(err, http.ErrServerClosed) {
			return errors.New("HTTP listener failed")
		}
		return nil
	}
}

func healthcheck() error {
	host, port, err := net.SplitHostPort(envOr("LISTEN_ADDR", ":8080"))
	if err != nil {
		return errors.New("invalid listen address")
	}
	if host == "" || host == "0.0.0.0" || host == "::" {
		host = "127.0.0.1"
	}
	client := http.Client{Timeout: 3 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
	response, err := client.Get("http://" + net.JoinHostPort(host, port) + "/readyz")
	if err != nil {
		return errors.New("readiness probe failed")
	}
	defer response.Body.Close()
	if response.StatusCode != http.StatusOK {
		return errors.New("service is not ready")
	}
	return nil
}
