FROM golang:1.25-bookworm@sha256:3b4a11519ad929d1e1d261a12cff056f0c85b735253d7d861346b9c6f8b36437 AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY *.go ./
COPY live_schema.json message_schema.json message_categories.json ./
COPY migrations ./migrations
COPY internal/modelreport ./internal/modelreport
COPY cmd/model-eval/cases.json cmd/model-eval/schema.json cmd/model-eval/instructions.txt ./cmd/model-eval/
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/payments .

FROM scratch
COPY --from=build /etc/ssl/certs/ca-certificates.crt /etc/ssl/certs/ca-certificates.crt
COPY --from=build /out/payments /payments
USER 65532:65532
EXPOSE 8080
ENTRYPOINT ["/payments"]
