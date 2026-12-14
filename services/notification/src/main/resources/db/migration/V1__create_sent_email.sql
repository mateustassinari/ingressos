-- E-mails já enviados. A chave é o id da tarefa, calculado a partir do evento: uma tarefa repetida
-- encontra o registro e não envia de novo.
CREATE TABLE sent_email (
    notification_id uuid         PRIMARY KEY,
    kind            varchar(30)  NOT NULL,
    recipient       varchar(320) NOT NULL,
    subject         varchar(200) NOT NULL,
    body            text         NOT NULL,
    sent_at         timestamptz  NOT NULL
);
