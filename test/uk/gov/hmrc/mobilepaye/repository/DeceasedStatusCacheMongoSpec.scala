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

import com.typesafe.config.ConfigFactory
import org.scalatest.Outcome
import play.api.Configuration
import uk.gov.hmrc.crypto.{OnewayCryptoFactory, PlainText}
import uk.gov.hmrc.domain.Nino
import uk.gov.hmrc.mobilepaye.config.MobilePayeConfig
import uk.gov.hmrc.mobilepaye.utils.BaseSpec
import uk.gov.hmrc.mongo.MongoComponent
import uk.gov.hmrc.mongo.test.DefaultPlayMongoRepositorySupport
import DeceasedStatusCacheMongoSpec.*
import org.mongodb.scala.model.Filters
import org.scalatest.OptionValues.*

import scala.concurrent.{ExecutionContext, Future}

class DeceasedStatusCacheMongoSpec extends BaseSpec with DefaultPlayMongoRepositorySupport[DeceasedStatus] {
  override lazy val appConfig: MobilePayeConfig = config(true)
  override protected val repository: DeceasedStatusCacheMongo = mongoDbCache(mongoComponent, appConfig)

  "DeceasedStatusCacheMongo" should {

    val hasher = OnewayCryptoFactory.sha(appConfig.ninoHashKey)
    val hashedNino = hasher.hash(PlainText(nino.value)).value

    "add an entry direct to the cache" in {
      await(deleteAll())

      await(repository.add(nino, true))

      val storedEntry = await(find(Filters.equal("nino", hashedNino)).map(_.headOption))
      storedEntry.value.nino     should be(hashedNino)
      storedEntry.value.deceased should be(true)
    }

    "retrieve an existing entry direct from the cache" in {
      await(deleteAll())
      await(insert(DeceasedStatus(hashedNino, true)))

      val storedEntry = await(repository.get(nino))

      storedEntry.value should be(true)
    }

    "retrieve empty when no entry exists" in {
      await(deleteAll())

      val storedEntry = await(repository.get(nino))

      storedEntry shouldBe None
    }

    "delete an existing entry from the cache" in {
      await(deleteAll())
      await(insert(DeceasedStatus(hashedNino, true)))

      await(repository.delete(nino))

      val storedEntry = await(find(Filters.equal("nino", hashedNino)).map(_.headOption))
      storedEntry shouldBe None
    }

  }

  override def withFixture(test: NoArgTest): Outcome = super.withFixture(test)
}

class DisabledDeceasedStatusCacheMongoSpec extends BaseSpec with DefaultPlayMongoRepositorySupport[DeceasedStatus] {

  private val mockRemote = mock[DeceasedStatusProvider]
  override lazy val appConfig: MobilePayeConfig = config(false)
  override protected val repository: DeceasedStatusCacheMongo = mongoDbCache(mongoComponent, appConfig)

  "Disabled DeceasedStatusCacheMongo" should {

    "fetch and return remote result N times for N consecutive calls " in {

      val calls = 3

      (mockRemote
        .apply(_: Nino))
        .expects(nino)
        .returning(Future.successful(true))
        .repeat(calls)

      for (_ <- 1 to calls) {
        val result = await(repository.withCache(nino)(mockRemote))
        result should be(true)
      }

    }

    "propagate remote error" in {

      (mockRemote
        .apply(_: Nino))
        .expects(nino)
        .returning(Future.failed(new RuntimeException("thrown for testing")))

      val exception = intercept[RuntimeException] {
        await(repository.withCache(nino)(mockRemote))
      }

      exception.getMessage should be("thrown for testing")
    }

  }

  override def withFixture(test: NoArgTest): Outcome = super.withFixture(test)
}

class EnabledDeceasedStatusCacheMongoSpec extends BaseSpec with DefaultPlayMongoRepositorySupport[DeceasedStatus] {

  private val mockRemote = mock[DeceasedStatusProvider]
  override lazy val appConfig: MobilePayeConfig = config(true)
  override protected val repository: DeceasedStatusCacheMongo = mongoDbCache(mongoComponent, appConfig)

  "Enabled DeceasedStatusCacheMongo" should {

    "fetch and return remote result once for N consecutive calls" in {

      val calls = 3

      (mockRemote
        .apply(_: Nino))
        .expects(nino)
        .returning(Future.successful(true))
        .once()

      // seed the cache with the expected result
      val hasher = OnewayCryptoFactory.sha(appConfig.ninoHashKey)
      val hashedNino = hasher.hash(PlainText(nino.value)).value
      await(insert(DeceasedStatus(hashedNino, true)))

      for (_ <- 1 to calls) {
        val result = await(repository.withCache(nino)(mockRemote))
        result should be(true)
      }
    }

    "propagate remote error" in {

      (mockRemote
        .apply(_: Nino))
        .expects(nino)
        .returning(Future.failed(new RuntimeException("thrown for testing")))

      val exception = intercept[RuntimeException] {
        await(repository.withCache(nino)(mockRemote))
      }

      exception.getMessage should be("thrown for testing")
    }

  }

  override def withFixture(test: NoArgTest): Outcome = super.withFixture(test)
}

object DeceasedStatusCacheMongoSpec {

  def config(enabled: Boolean): MobilePayeConfig = {
    val config: Configuration = Configuration(
      ConfigFactory.parseString(s"""
           |microservice.services.internal-auth.resource-type=localhostHip
           |mongodb.ttlSecond=86400
           |mongodb.deceasedStatusCache.ttl=1d
           |mongodb.deceasedStatusCache.enabled=$enabled
           |mongodb.hashKey=c29tZS1sb25nLXRlc3QtaGFzaC1rZXk
           |""".stripMargin)
    )
    MobilePayeConfig(config)
  }

  def mongoDbCache(mongoComponent: MongoComponent, config: MobilePayeConfig)(implicit ec: ExecutionContext): DeceasedStatusCacheMongo = {
    new DeceasedStatusCacheMongo(mongoComponent, config)
  }

}
