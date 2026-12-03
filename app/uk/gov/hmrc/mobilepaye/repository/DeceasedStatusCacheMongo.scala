/*
 * Copyright 2026 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.mobilepaye.repository

import com.google.inject.ImplementedBy
import com.mongodb.client.model.ReplaceOptions
import org.mongodb.scala.model.Filters.equal
import org.mongodb.scala.model.Indexes.ascending
import org.mongodb.scala.model.{IndexModel, IndexOptions}
import play.api.libs.json.{Format, Json}
import uk.gov.hmrc.crypto.{OnewayCryptoFactory, PlainText, Sha512Crypto}
import uk.gov.hmrc.domain.Nino
import uk.gov.hmrc.mobilepaye.config.MobilePayeConfig
import uk.gov.hmrc.mongo.MongoComponent
import uk.gov.hmrc.mongo.play.json.PlayMongoRepository
import uk.gov.hmrc.mongo.play.json.formats.MongoJavatimeFormats

import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.{Inject, Singleton}
import scala.concurrent.{ExecutionContext, Future}

case class DeceasedStatus(nino: String, deceased: Boolean, createdAt: Instant = Instant.now()) {}

object DeceasedStatus {
  implicit val dateFormat: Format[Instant] = MongoJavatimeFormats.instantFormat
  implicit val format: Format[DeceasedStatus] = Json.format[DeceasedStatus]
}

@ImplementedBy(classOf[DeceasedStatusCacheMongo])
trait DeceasedStatusCache {
  def withCache(nino: Nino)(f: (nino: Nino) => Future[Boolean]): Future[Boolean]
}

type DeceasedStatusProvider = (nino: Nino) => Future[Boolean]

@Singleton
class DeceasedStatusCacheMongo @Inject() (mongo: MongoComponent, appConfig: MobilePayeConfig)(implicit executionContext: ExecutionContext)
    extends PlayMongoRepository[DeceasedStatus](
      collectionName = "deceased-status",
      mongoComponent = mongo,
      domainFormat   = DeceasedStatus.format,
      replaceIndexes = true,
      indexes = Seq(
        IndexModel(ascending("createdAt"),
                   IndexOptions()
                     .background(false)
                     .name("createdAt")
                     .expireAfter(appConfig.deceasedStatusCacheTtl.getSeconds, TimeUnit.SECONDS)
                  ),
        IndexModel(ascending("nino"),
                   IndexOptions()
                     .background(false)
                     .name("nino")
                     .unique(true)
                     .sparse(true)
                  )
      )
    )
    with DeceasedStatusCache {

  private val hasher: Sha512Crypto = OnewayCryptoFactory.sha(appConfig.ninoHashKey)
  private val cacheEnabled = appConfig.deceasedStatusCacheEnabled

  def withCache(nino: Nino)(f: DeceasedStatusProvider): Future[Boolean] = {

    if (cacheEnabled) {
      val hashedNino = hashNino(nino)
      val queryFilter = withHashedNino(hashedNino)

      val deceased = collection
        .find(queryFilter)
        .toFuture()
        .map(_.headOption.map(_.deceased))

      deceased.flatMap {
        case Some(deceasedStatus) => Future.successful(deceasedStatus)
        case None =>
          f(nino).flatMap { fetchedDeceasedStatus =>
            collection.replaceOne(queryFilter, DeceasedStatus(hashedNino, fetchedDeceasedStatus), ReplaceOptions().upsert(true))
              .toFuture()
              .map(_ => fetchedDeceasedStatus)
          }
      }
    } else {
      f(nino)
    }

  }

  def get(nino: Nino): Future[Option[Boolean]] = {
    val hashedNino = hashNino(nino)
    val queryFilter = withHashedNino(hashedNino)
    collection.find(queryFilter).toFuture().map(_.headOption.map(_.deceased))
  }

  def add(nino: Nino, deceased: Boolean): Future[Unit] = {
    val hashedNino = hashNino(nino)
    val queryFilter = withHashedNino(hashedNino)
    collection
      .replaceOne(queryFilter, DeceasedStatus(hashedNino, deceased), ReplaceOptions().upsert(true))
      .toFuture()
      .map(_ => ())
  }

  def delete(nino: Nino): Future[Unit] = {
    val hashedNino = hashNino(nino)
    val queryFilter = withHashedNino(hashedNino)
    collection.deleteOne(queryFilter).toFuture().map(_ => ())
  }

  private def hashNino(nino: Nino) = hasher.hash(PlainText(nino.value)).value

  private def withHashedNino(hashedNino: String) = equal("nino", hashedNino)

}
