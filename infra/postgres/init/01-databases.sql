-- Um database por serviço: nenhum serviço lê ou escreve no banco de outro.
-- Os schemas de cada módulo do principal são criados pelas migrações do próprio módulo.
CREATE DATABASE queue;
CREATE DATABASE inventory;
CREATE DATABASE principal;
CREATE DATABASE notification;
